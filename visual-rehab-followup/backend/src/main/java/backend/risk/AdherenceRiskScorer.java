package backend.risk;

import backend.entity.FollowupRecord;
import backend.entity.Patient;
import backend.entity.ScaleRecord;
import backend.mapper.FollowupRecordMapper;
import backend.mapper.ScaleRecordMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 可解释依从性风险评分卡（0-100）。
 *
 * <p>六个因子：近7日均值低（30）、14天趋势下降斜率（20）、近7天缺卡率（15）、
 * 训练/遮盖未达标占比（20）、随访逾期（10）、量表负向（5）。权重与切点来自
 * alert_rules.ADHERENCE_RISK.params_json，由后台维护；未配置时用默认值。</p>
 *
 * <p>输出包含每个因子的 raw / weight / contribution，供前端展示"风险分怎么来的"，
 * 也是论文里可解释性的依据。</p>
 */
@Component
public class AdherenceRiskScorer {

    private static final int CHECKIN_TYPE = 4;

    @Autowired
    private FollowupRecordMapper followupRecordMapper;

    @Autowired
    private ScaleRecordMapper scaleRecordMapper;

    public record Factor(String code, String name, double raw, double weight, double contribution) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", code);
            m.put("name", name);
            m.put("raw", round4(raw));
            m.put("weight", weight);
            m.put("contribution", round1(contribution));
            return m;
        }
    }

    public static class Assessment {
        public boolean sufficient;
        public int score;
        public int level;
        public List<Factor> factors = new ArrayList<>();
        public Map<String, Object> window = new LinkedHashMap<>();
        public String summary = "";
    }

    public Assessment score(Patient patient, Map<String, Object> params) {
        Assessment a = new Assessment();
        if (patient == null || patient.getId() == null) {
            return a;
        }
        LocalDate today = LocalDate.now();
        LocalDateTime from = today.minusDays(13).atStartOfDay();

        List<FollowupRecord> recent = followupRecordMapper.selectList(new LambdaQueryWrapper<FollowupRecord>()
                .eq(FollowupRecord::getPatientId, patient.getId())
                .eq(FollowupRecord::getFollowupType, CHECKIN_TYPE)
                .isNotNull(FollowupRecord::getComplianceScore)
                .ge(FollowupRecord::getFollowupDate, from)
                .orderByAsc(FollowupRecord::getFollowupDate));
        if (recent.size() < 2) {
            a.sufficient = false;
            a.summary = "近14天打卡不足2次，暂不评分";
            return a;
        }
        a.sufficient = true;

        Map<String, Object> weights = sub(params, "weights");
        Map<String, Object> cutoffs = sub(params, "cutoffs");
        Map<String, Object> p = sub(params, "params");
        int windowDays = (int) num(p, "windowDays", 7);
        double slopeRef = num(p, "trendSlopeRef", 1.0);
        double overdueRef = num(p, "overdueRefDays", 14);
        double wAvg = num(weights, "avg", 30);
        double wTrend = num(weights, "trend", 20);
        double wMiss = num(weights, "miss", 15);
        double wBad = num(weights, "badItem", 20);
        double wOverdue = num(weights, "overdue", 10);
        double wScale = num(weights, "scale", 5);

        // 1) 近 windowDays 日均值（无则退化用 14 天内可用分值）
        LocalDate winStart = today.minusDays(windowDays - 1L);
        List<FollowupRecord> win7 = new ArrayList<>();
        for (FollowupRecord r : recent) {
            if (r.getFollowupDate() != null && !r.getFollowupDate().toLocalDate().isBefore(winStart)) {
                win7.add(r);
            }
        }
        double avg7 = 0;
        List<FollowupRecord> avgSource = win7.isEmpty() ? recent : win7;
        for (FollowupRecord r : avgSource) {
            avg7 += r.getComplianceScore();
        }
        avg7 = avg7 / avgSource.size();
        double fAvg = clamp((5.0 - avg7) / 4.0);

        // 2) 趋势斜率（最小二乘，按天为 x）
        LocalDate base = recent.get(0).getFollowupDate().toLocalDate();
        double slope = 0;
        if (recent.size() >= 3) {
            double n = recent.size();
            double sx = 0, sy = 0, sxx = 0, sxy = 0;
            for (FollowupRecord r : recent) {
                double x = ChronoUnit.DAYS.between(base, r.getFollowupDate().toLocalDate());
                double y = r.getComplianceScore();
                sx += x;
                sy += y;
                sxx += x * x;
                sxy += x * y;
            }
            double denom = n * sxx - sx * sx;
            if (denom > 0) {
                slope = (n * sxy - sx * sy) / denom;
            }
        }
        double fTrend = clamp(-slope / slopeRef);

        // 3) 缺卡率
        Map<LocalDate, Boolean> walked = new LinkedHashMap<>();
        for (FollowupRecord r : recent) {
            if (r.getFollowupDate() != null) {
                LocalDate d = r.getFollowupDate().toLocalDate();
                if (!d.isBefore(winStart) && !d.isAfter(today)) {
                    walked.put(d, true);
                }
            }
        }
        int missingDays = Math.max(0, windowDays - walked.size());
        double fMiss = missingDays * 1.0 / windowDays;

        // 4) 训练/遮盖未达标占比（按结构化列；历史无列则记 0 并说明）
        List<FollowupRecord> badBase = win7.isEmpty() ? recent : win7;
        int eligible = 0, badDays = 0;
        for (FollowupRecord r : badBase) {
            boolean hasCols = r.getTrainingScore() != null || r.getWearScore() != null;
            if (!hasCols) {
                continue;
            }
            eligible++;
            if ((r.getTrainingScore() != null && r.getTrainingScore() == 3)
                    || (r.getWearScore() != null && r.getWearScore() == 3)) {
                badDays++;
            }
        }
        double fBad = eligible == 0 ? 0 : badDays * 1.0 / eligible;

        // 5) 随访/复查逾期
        int overdueDays = 0;
        if (patient.getNextFollowupDate() != null && patient.getNextFollowupDate().isBefore(today)) {
            overdueDays = (int) ChronoUnit.DAYS.between(patient.getNextFollowupDate(), today);
        }
        double fOverdue = clamp(overdueDays / overdueRef);

        // 6) 量表负向（COMPLIANCE7，近14天最近一次为"依从性差/严重不依从"）
        String scaleLevel = null;
        List<ScaleRecord> scales = scaleRecordMapper.selectList(new LambdaQueryWrapper<ScaleRecord>()
                .eq(ScaleRecord::getPatientId, patient.getId())
                .eq(ScaleRecord::getScaleId, 1L)
                .ge(ScaleRecord::getAssessDate, today.minusDays(13).atStartOfDay())
                .orderByDesc(ScaleRecord::getAssessDate)
                .last("LIMIT 1"));
        if (!scales.isEmpty()) {
            scaleLevel = scales.get(0).getResultLevel();
        }
        double fScale = (scaleLevel != null && (scaleLevel.contains("严重") || scaleLevel.contains("差"))) ? 1 : 0;

        List<Factor> factors = new ArrayList<>();
        factors.add(new Factor("avg", "近" + windowDays + "日均值低（" + round1(avg7) + "/5）", fAvg, wAvg, fAvg * wAvg));
        factors.add(new Factor("trend", "依从性下降趋势（斜率 " + round2(slope) + "/日）", fTrend, wTrend, fTrend * wTrend));
        factors.add(new Factor("miss", "近" + windowDays + "天缺卡 " + missingDays + " 天", fMiss, wMiss, fMiss * wMiss));
        factors.add(new Factor("badItem", "训练/遮盖未达标 " + badDays + "/" + eligible + " 次", fBad, wBad, fBad * wBad));
        factors.add(new Factor("overdue", "随访/复查逾期 " + overdueDays + " 天", fOverdue, wOverdue, fOverdue * wOverdue));
        factors.add(new Factor("scale", "量表负向" + (scaleLevel == null ? "（无记录）" : "（" + scaleLevel + "）"), fScale, wScale, fScale * wScale));

        double total = 0;
        for (Factor f : factors) {
            total += f.contribution();
        }
        int score = (int) Math.round(Math.min(100, total));
        int l1 = (int) num(cutoffs, "level1", 30);
        int l2 = (int) num(cutoffs, "level2", 50);
        int l3 = (int) num(cutoffs, "level3", 70);
        int level = score >= l3 ? 3 : score >= l2 ? 2 : score >= l1 ? 1 : 0;

        a.score = score;
        a.level = level;
        a.factors = factors;
        Map<String, Object> window = new LinkedHashMap<>();
        window.put("checkins14", recent.size());
        window.put("avg7", round2(avg7));
        window.put("slope", round2(slope));
        window.put("missingDays", missingDays);
        window.put("badDays", badDays);
        window.put("badEligible", eligible);
        window.put("overdueDays", overdueDays);
        window.put("scaleLevel", scaleLevel == null ? "" : scaleLevel);
        List<Map<String, Object>> series = new ArrayList<>();
        for (FollowupRecord r : recent) {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("date", r.getFollowupDate().toLocalDate().toString());
            d.put("score", r.getComplianceScore());
            if (r.getTrainingScore() != null) {
                d.put("training", r.getTrainingScore());
            }
            if (r.getWearScore() != null) {
                d.put("wear", r.getWearScore());
            }
            if (r.getOutdoorScore() != null) {
                d.put("outdoor", r.getOutdoorScore());
            }
            series.add(d);
        }
        window.put("series", series);
        a.window = window;

        StringBuilder sb = new StringBuilder();
        sb.append("依从性风险评分 ").append(score).append("/100");
        if (level > 0) {
            sb.append("（").append(level == 3 ? "三级" : level == 2 ? "二级" : "一级").append("）");
        }
        sb.append("：");
        List<String> parts = new ArrayList<>();
        for (Factor f : factors) {
            if (f.contribution() >= 0.5) {
                parts.add(f.name() + " +" + Math.round(f.contribution()));
            }
        }
        sb.append(parts.isEmpty() ? "各因子均在正常范围" : String.join("、", parts));
        a.summary = sb.toString();
        return a;
    }

    public Map<String, Object> evidence(Assessment a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("score", a.score);
        m.put("level", a.level);
        m.put("summary", a.summary);
        List<Map<String, Object>> fs = new ArrayList<>();
        for (Factor f : a.factors) {
            fs.add(f.toMap());
        }
        m.put("factors", fs);
        m.put("window", a.window);
        return m;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> sub(Map<String, Object> root, String key) {
        if (root == null) {
            return null;
        }
        Object v = root.get(key);
        return v instanceof Map ? (Map<String, Object>) v : null;
    }

    private static double num(Map<String, Object> map, String key, double def) {
        if (map == null) {
            return def;
        }
        Object v = map.get(key);
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        if (v != null) {
            try {
                return Double.parseDouble(String.valueOf(v));
            } catch (NumberFormatException ignored) {
            }
        }
        return def;
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static double round2(double v) {
        return Math.round(v * 100d) / 100d;
    }

    private static double round1(double v) {
        return Math.round(v * 10d) / 10d;
    }

    private static double round4(double v) {
        return Math.round(v * 10000d) / 10000d;
    }
}
