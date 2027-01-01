package com.bidunnn.musehub.core.database

enum class VpnConflictPolicy { ASK_ON_CONFLICT, AUTO_SWITCH_ON_OPEN }
enum class IsolationMode { SHARED_POOL, DEDICATED_SLOT }
enum class AuthState { LOGGED_IN, LOGGED_OUT, UNKNOWN }
enum class AutoApproveLevel { L0_OFF, L1_WATCH, L2_TRUST, L3_AUTO }
enum class TunnelKind { DIRECT, SOCKS5, HTTP, HTTPS, WIREGUARD, AMNEZIA_WG, WARP_MASQUE }
enum class ApprovalCategory { BROWSE, UPLOAD, ACTION, CONNECTOR_READ, CHECKOUT, PURCHASE, PAYMENT, BILLING, PERMANENT_DELETE }
enum class ApprovalDecision { ALLOW, ALWAYS_ALLOW, DENY, BLOCKED, SKIP, FAILED }
enum class ApprovalSource { AUTO_L2, AUTO_L3, MANUAL, HARD_BLOCKED, UNDONE }
enum class SkillKind { SKILL, PROMPT, STOCK }
enum class SkillFormat { MD, TXT, JSON }
enum class TaskStatus { QUEUED, WORKING, REVIEW, DONE, FAILED }
enum class DownloadSource { HTTP, BLOB, DATA }
enum class DownloadStatus { RUNNING, COMPLETE, FAILED }
