# RAG 评测与验收脚本输出目录

运行以下脚本后，报告与人工盲评表会写入本目录：

```bash
# 1) 检索消融 + 阈值扫描（需 pgvector 已启动、后端 8080、管理员账号）
python -X utf8 backend/scripts/rag_eval.py
# → rag_eval_report.md

# 2) 生成质量 LLM-as-judge + 人工盲评表（需 DASHSCOPE_API_KEY、patient01 演示账号）
python -X utf8 backend/scripts/rag_judge_eval.py
# → rag_judge_report.md、rag_manual_review_sheet.csv（交 2-3 位康复师盲评）

# 3) 可解释风险评分与预警闭环（需 MYSQL_PWD、管理员账号、演示患者 patient01）
python -X utf8 backend/scripts/alert_rule_check.py
# 只在终端输出断言，测试数据自动清理

# 4) 旧口径回归（勿改断言）
python -X utf8 backend/scripts/ai_scope_check.py
python -X utf8 backend/scripts/checkin_scope_check.py
python -X utf8 backend/scripts/region_scope_check.py
```

环境变量：

| 变量 | 用途 | 默认 |
|---|---|---|
| `BASE` | 后端地址 | `http://127.0.0.1:8080` |
| `ADMIN_USER` / `ADMIN_PASS` | 管理员登录 | `admin` / `123456` |
| `DASHSCOPE_API_KEY` | 真实调用模型（judge、embedding、rerank） | 无 |
| `MYSQL_PWD` | MySQL root 口令（checkin/alert_rule 脚本） | 无 |
| `MYSQL_BIN` | mysql 客户端路径 | `D:/Program Files/MYSQL/mysql-8.0.46-winx64/bin/mysql.exe` |
| `MODES` | rag_eval 只跑指定模式，如 `hybrid` | 全部五模式 |
| `LIMIT` | rag_judge_eval 调试时限制条数 | 0（全部 76 条） |

> 报告文件为运行时产物，运行脚本后生成；如果只拿到代码，可先看 `backend/docs/需求对齐_v1.8.md` 了解口径。
