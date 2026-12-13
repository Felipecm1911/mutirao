// Espelho dos records da API (backend/src/main/java/br/com/mutirao).

export type Me = { id: string; name: string; email: string }

export type OrgRole = 'OWNER' | 'ADMIN' | 'MEMBER'
export type ProjectRole = 'MANAGER' | 'MEMBER' | 'VIEWER'
export type Category = 'TODO' | 'IN_PROGRESS' | 'DONE'
export type Priority = 'LOW' | 'MEDIUM' | 'HIGH' | 'URGENT'

export type OrgSummary = { id: string; name: string; role: OrgRole; memberCount: number }
export type OrgMember = { id: string; name: string; email: string; role: OrgRole; joinedAt: string }
export type OrgDetail = { id: string; name: string; role: OrgRole; members: OrgMember[] }
export type Team = { id: string; name: string; description: string; members: { id: string; name: string }[] }
export type Invite = { id: string; email: string; role: OrgRole; invitedBy: string; expiresAt: string }
export type InvitePreview = { orgName: string; email: string; invitedBy: string }

export type ProjectSummary = {
  id: string
  key: string
  name: string
  description: string
  archived: boolean
  role: ProjectRole
  total: number
  done: number
  overdue: number
}
export type Column = { id: string; name: string; position: number; category: Category; wipLimit: number | null }
export type Label = { id: string; name: string; color: string }
export type ProjectMember = { id: string; name: string; email: string; role: ProjectRole }
export type Project = {
  id: string
  orgId: string
  key: string
  name: string
  description: string
  archived: boolean
  role: ProjectRole
  version: number
  columns: Column[]
  labels: Label[]
  members: ProjectMember[]
}

export type TaskSummary = {
  id: string
  projectId: string
  ref: string
  number: number
  title: string
  columnId: string
  position: number
  priority: Priority
  startDate: string | null
  dueDate: string | null
  completedAt: string | null
  assigneeIds: string[]
  labelIds: string[]
  commentCount: number
  attachmentCount: number
  version: number
}
export type TaskDetail = Omit<TaskSummary, 'position' | 'commentCount' | 'attachmentCount'> & {
  projectId: string
  description: string
  createdBy: string
  createdAt: string
  updatedAt: string
}

export type Change = { field: string; from: string | null; to: string | null }
export type HistoryEvent = {
  id: number
  taskId: string | null
  taskRef: string
  actorId: string
  actorName: string
  type: 'CREATED' | 'UPDATED' | 'MOVED' | 'COMMENTED' | 'COMMENT_DELETED' | 'ATTACHED' | 'ATTACHMENT_DELETED' | 'DELETED'
  changes: Change[]
  at: string
}

export type Comment = {
  id: string
  authorId: string
  authorName: string
  body: string
  createdAt: string
  editedAt: string | null
}
export type Attachment = {
  id: string
  filename: string
  contentType: string
  size: number
  uploaderId: string
  uploaderName: string
  createdAt: string
}

export type Notification = {
  id: number
  type: 'ASSIGNED' | 'MENTIONED' | 'COMMENTED' | 'COMPLETED' | 'DUE_SOON' | 'JOINED'
  projectId: string | null
  taskId: string | null
  actorName: string | null
  text: string
  read: boolean
  at: string
}

export type Report = {
  totals: { total: number; open: number; done: number; overdue: number; dueThisWeek: number; progress: number }
  weekly: { start: string; created: number; completed: number }[]
  byAssignee: { userId: string | null; name: string | null; open: number; overdue: number; done: number }[]
  burnup: { date: string; total: number; done: number }[]
  byColumn: { key: string; label: string; count: number }[]
  byPriority: { key: Priority; label: string; count: number }[]
}

export type TaskFilters = { q?: string; assignee?: string; label?: string; priority?: Priority; due?: string; status?: string }
