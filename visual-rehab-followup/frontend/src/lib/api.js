import { http, downloadFile, uploadFile } from './http'

export const authApi = {
  login: (username, password) => http.post('/user/login', { username, password }),
  register: (payload) => http.post('/user/register', payload),
  info: () => http.get('/user/info'),
}

export const aiApi = {
  status: () => http.get('/ai/status'),
  conversations: (params) => http.get('/ai/conversations', params),
  conversation: (id) => http.get(`/ai/conversation/${id}`),
  messages: (id) => http.get(`/ai/conversation/${id}/messages`),
  remove: (id) => http.del(`/ai/conversation/${id}`),
  transfer: (id, reason) => http.put(`/ai/conversation/${id}/transfer`, { reason }),
  handleTransfer: (id) => http.put(`/ai/conversation/${id}/transfer/handle`),
  close: (id) => http.put(`/ai/conversation/${id}/close`),
  feedback: (messageId, payload) => http.post(`/ai/message/${messageId}/feedback`, payload),
}

export const kbApi = {
  docs: () => http.get('/ai/kb/docs'),
  chunks: (params) => http.get('/ai/kb/chunks', params),
  importJsonl: (jsonl) => http.post('/ai/kb/import', { jsonl }),
  reindex: () => http.post('/ai/kb/reindex'),
  toggle: (id) => http.put(`/ai/kb/chunk/${id}/toggle`),
  removeDoc: (id) => http.del(`/ai/kb/doc/${id}`),
  search: (payload) => http.post('/ai/kb/search', payload),
  logs: (params) => http.get('/ai/kb/logs', params),
  gaps: (params) => http.get('/ai/kb/gaps', params),
}

export const alertRuleApi = {
  list: () => http.get('/alert/rule/list'),
  update: (id, payload) => http.put(`/alert/rule/${id}`, payload),
}

export const workbenchApi = {
  summary: () => http.get('/workbench/summary'),
  todo: (type) => http.get('/workbench/todo', type ? { type } : undefined),
  wsOnline: () => http.get('/workbench/ws/online'),
}

export const alertApi = {
  page: (params) => http.get('/alert/page', params),
  unhandledCount: () => http.get('/alert/unhandled-count'),
  handle: (id, handleRemark, handleResult) => http.put(`/alert/${id}/handle`, { handleRemark, handleResult }),
  scan: () => http.post('/alert/scan'),
  effectStats: () => http.get('/alert/effect-stats'),
}

export const followupApi = {
  page: (params) => http.get('/followup/page', params),
  detail: (id) => http.get(`/followup/${id}`),
  create: (payload) => http.post('/followup', payload),
  update: (id, payload) => http.put(`/followup/${id}`, payload),
  remove: (id) => http.del(`/followup/${id}`),
  statistics: () => http.get('/followup/statistics'),
}

export const patientApi = {
  page: (params) => http.get('/patient/page', params),
  detail: (id) => http.get(`/patient/${id}`),
  create: (payload) => http.post('/patient', payload),
  update: (id, payload) => http.put(`/patient/${id}`, payload),
  remove: (id) => http.del(`/patient/${id}`),
  phone: (id) => http.get(`/patient/${id}/phone`),
  close: (id, reason) => http.post(`/patient/${id}/close`, { reason }),
  reopen: (id) => http.post(`/patient/${id}/reopen`),
}

export const fileApi = {
  upload: (file, subDir) => uploadFile('/file/upload', file, { subDir }),
}

export const medicalApi = {
  page: (params) => http.get('/medical-record/page', params),
  detail: (id) => http.get(`/medical-record/${id}`),
  create: (payload) => http.post('/medical-record', payload),
  update: (id, payload) => http.put(`/medical-record/${id}`, payload),
  remove: (id) => http.del(`/medical-record/${id}`),
}

export const scaleApi = {
  list: (params) => http.get('/scale/list', params),
  records: (params) => http.get('/scale-record/page', params),
  record: (id) => http.get(`/scale-record/${id}`),
  submit: (payload) => http.post('/scale-record', payload),
  trend: (patientId, scaleId) => http.get('/scale-record/trend', { patientId, scaleId }),
}

export const dashboardApi = {
  overview: () => http.get('/dashboard/overview'),
  diseaseDistribution: () => http.get('/dashboard/disease-distribution'),
  followupType: () => http.get('/dashboard/followup-type'),
  followupTrend: (days = 7) => http.get('/dashboard/followup-trend', { days }),
  patientTrend: (days = 7) => http.get('/dashboard/patient-trend', { days }),
  consultantRank: () => http.get('/dashboard/consultant-rank'),
  hospitalComparison: () => http.get('/dashboard/hospital-comparison'),
}

export const faqApi = {
  page: (params) => http.get('/ai/faq/page', params),
  detail: (id) => http.get(`/ai/faq/${id}`),
  create: (payload) => http.post('/ai/faq', payload),
  update: (id, payload) => http.put(`/ai/faq/${id}`, payload),
  remove: (id) => http.del(`/ai/faq/${id}`),
}

export const hospitalApi = {
  page: (params) => http.get('/admin/hospital/page', params),
  options: () => http.get('/admin/hospital/list'),
  create: (payload) => http.post('/admin/hospital', payload),
  update: (id, payload) => http.put(`/admin/hospital/${id}`, payload),
  remove: (id) => http.del(`/admin/hospital/${id}`),
}

export const adminUserApi = {
  page: (params) => http.get('/admin/user/page', params),
  detail: (id) => http.get(`/admin/user/${id}`),
  create: (payload) => http.post('/admin/user', payload),
  update: (id, payload) => http.put(`/admin/user/${id}`, payload),
  // 后端这两个接口收的是 @RequestParam，不是 JSON body
  setStatus: (id, accountStatus) =>
    http.put(`/admin/user/${id}/status`, undefined, { params: { accountStatus } }),
  resetPassword: (id, newPassword) =>
    http.put(`/admin/user/${id}/reset-password`, undefined, { params: { newPassword } }),
  resign: (id, payload) => http.put(`/admin/user/${id}/resign`, payload),
}

export const operationLogApi = {
  page: (params) => http.get('/operation-log/page', params),
}

/**
 * 科研数据导出：提交申请 → 管理员审批 → 通过后下载匿名化 CSV
 */
export const researchApi = {
  page: (params) => http.get('/research/page', params),
  apply: (payload) => http.post('/research/apply', payload),
  approve: (id, pass, remark) =>
    http.post(`/research/${id}/approve`, undefined, { params: { pass, remark } }),
  download: (id) => downloadFile(`/research/${id}/export`, { filename: `research_dataset_${id}.csv` }),
}

export const scheduleApi = {
  page: (params) => http.get('/admin/schedule/page', params),
  calendar: (month) => http.get('/admin/schedule/calendar', { month }),
  create: (payload) => http.post('/admin/schedule', payload),
  update: (id, payload) => http.put(`/admin/schedule/${id}`, payload),
  remove: (id) => http.del(`/admin/schedule/${id}`),
}

export const blacklistApi = {
  page: (params) => http.get('/blacklist/page', params),
  create: (payload) => http.post('/blacklist', payload),
  release: (id) => http.put(`/blacklist/${id}/release`),
  remove: (id) => http.del(`/blacklist/${id}`),
}

/**
 * 患者自助端：所有接口的患者身份由后端从 token 反查，
 * 这里不传 patientId，避免前端拼参数就能越权。
 */
export const portalApi = {
  overview: () => http.get('/portal/overview'),
  followups: (params) => http.get('/portal/followups', params),
  plans: () => http.get('/portal/plans'),
  scales: () => http.get('/portal/scales'),
  scaleRecords: (params) => http.get('/portal/scales/records', params),
  submitScale: (scaleId, answerScores) =>
    http.post('/portal/scales/submit', { scaleId, answerScores }),
  checkin: (payload) => http.post('/portal/checkin', payload),
}
