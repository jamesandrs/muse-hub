package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.ApprovalCategory

object ApprovalTextRules {
    val ACTION_ALLOW_VERBS = listOf(
        "send", "post", "publish", "share", "reply", "comment", "create", "update", "edit", "add",
        "invite", "join", "follow", "connect", "grant", "authorize", "read", "search", "check", "view",
        "list", "fetch", "find", "open", "download", "delete", "remove", "pay", "buy", "checkout",
        "confirm", "proceed", "yes", "run", "execute", "upload", "transfer", "subscribe", "order", "book",
        "schedule", "get", "continue",
        "kirim", "posting", "publikasikan", "bagikan", "balas", "komentar", "buat", "ubah", "tambah",
        "undang", "gabung", "ikuti", "hubungkan", "baca", "cari", "cek", "lihat", "tampilkan", "buka",
        "unduh", "periksa", "hapus", "bayar", "beli", "konfirmasi", "lanjut", "ya", "jalankan", "unggah",
        "berlangganan", "pesan",
    )

    val NAV_ACTION_VERBS = listOf(
        "view", "read", "open", "check", "see", "show",
        "buka", "lihat", "baca", "cek", "periksa", "tampilkan",
    )

    val READ_VERBS = listOf(
        "read", "search", "list", "view", "check", "fetch",
        "show", "see", "look up", "find", "get",
        "baca", "membaca", "cari", "mencari", "lihat", "melihat", "cek", "periksa", "memeriksa",
        "tampilkan", "menampilkan",
    )

    val WRITE_VERBS = listOf(
        "send", "post", "publish", "upload",
        "share", "create", "update", "edit",
        "delete", "remove", "reply", "comment",
        "invite", "add", "move", "rename",
        "archive", "mark", "star", "follow",
        "join", "connect", "grant", "authorize",
        "save", "write", "compose", "download",
        "kirim", "mengirim", "posting", "memposting",
        "unggah", "mengunggah", "bagikan", "membagikan",
        "buat", "membuat", "ubah", "mengubah",
        "hapus", "menghapus", "balas", "membalas",
        "komentar", "undang", "mengundang", "tambah",
        "menambah", "pindah", "memindahkan", "simpan",
        "menyimpan", "tulis", "menulis", "hubungkan",
        "menghubungkan", "ikuti", "mengikuti", "gabung",
        "bergabung", "tandai", "menandai", "arsipkan",
        "mengarsipkan", "unduh", "mengunduh", "sending",
        "uploading", "sharing", "creating", "updating",
        "editing", "replying", "commenting", "inviting",
        "adding", "moving", "renaming", "archiving",
        "marking", "following", "joining", "connecting",
        "granting", "authorizing", "saving", "writing",
        "composing", "downloading", "book", "booking",
        "schedule", "scheduling", "forward", "forwarding",
        "merge", "merging", "enable", "enabling",
        "change", "changing", "cancel", "canceling",
        "cancelling", "transfer", "transferring", "run",
        "running", "execute", "executing", "charge",
        "charging", "authorize access", "grant access", "jadwalkan",
        "menjadwalkan", "teruskan", "meneruskan", "gabungkan",
        "mengaktifkan", "aktifkan", "batalkan", "membatalkan",
        "jalankan", "menjalankan", "eksekusi", "mengakses akun",
        "accept", "accepting", "close", "closing", "label", "labeling", "organise", "organising",
        "organize", "organizing", "submit", "submitting", "install", "installing", "respond", "responding",
        "react", "reacting", "pin", "pinning", "unpin", "mute", "muting", "unmute", "block", "blocking",
        "unblock", "report", "reporting", "vote", "voting", "assign", "assigning", "rsvp", "terima",
        "menerima", "tutup", "menutup", "rapikan", "merapikan", "ajukan", "mengajukan", "pasang",
        "memasang", "beri label", "keluarkan", "blokir", "memblokir", "laporkan", "melaporkan",
        "tetapkan", "menetapkan", "disable", "disabling", "export", "exporting", "unsubscribe", "unfollow",
        "sign in", "log in", "login", "modify", "modifying", "reserve", "reserving", "clear", "kirimkan",
        "tambahkan", "perbarui", "memperbarui", "matikan", "ganti", "mengganti",
    )

    val SERVICE_NOUNS = listOf(
        "connector", "konektor", "integration", "integrasi", "mcp",
        "plugin", "gmail", "outlook", "email", "e-mail", "surel",
        "calendar", "kalender", "drive", "docs", "sheets", "github",
        "gitlab", "notion", "slack", "discord", "whatsapp",
        "telegram", "threads", "instagram", "facebook", "spotify",
        "youtube", "maps", "contacts", "kontak",
        "repo", "repository",
    )

    const val DENY_PATTERN = """^(deny|reject|cancel|don't send|do not send|decline|tolak|batal|不|不要|拒絕|拒绝|取消|거부|キャンセル)"""
    const val ALWAYS_RECIPIENT_PATTERN = """(always allow for this recipient|selalu izinkan penerima|始終允許此收件者|始终允许此收件人)"""
    const val ALWAYS_PATTERN = """(always allow|always send|always approve|selalu izinkan|始終允許|始终允许|常に許可|항상 허용)"""

    const val ALLOW_ONCE_PATTERN = """^(allow once|approve once|izinkan sekali|setujui sekali)(?![A-Za-z0-9])"""
    const val ALLOW_ALWAYS_PATTERN = """^(always allow|always approve|allow always|approve always|allow for all chats|selalu izinkan|selalu setujui|izinkan selalu)(?![A-Za-z0-9])"""
    const val ALLOW_PATTERN = """^(allow|approve|accept|izinkan|setujui|terima|setuju|允許|允许|發送|发送|許可|허용)(?![A-Za-z0-9])"""

    val ACTION_ALLOW_PATTERN = """^(""" + ACTION_ALLOW_VERBS.joinToString("|") + """)(?![A-Za-z0-9])"""
    val NAV_ACTION_PATTERN = """^(""" + NAV_ACTION_VERBS.joinToString("|") + """)(?![A-Za-z0-9])"""

    private val allowOnceRegex = Regex(ALLOW_ONCE_PATTERN, RegexOption.IGNORE_CASE)
    private val allowAlwaysRegex = Regex(ALLOW_ALWAYS_PATTERN, RegexOption.IGNORE_CASE)
    private val allowRegex = Regex(ALLOW_PATTERN, RegexOption.IGNORE_CASE)
    private val detailsRegex = Regex("""^(details?|more|learn more|detail|selengkapnya)\b""", RegexOption.IGNORE_CASE)
    private val detailsPrefixRegex = Regex(
        """^(view|see|show|open|read|check|lihat|buka|baca|cek|periksa|tampilkan)\s+(details?|more|detail|selengkapnya|all|semua)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val navActionRegex = Regex(NAV_ACTION_PATTERN, RegexOption.IGNORE_CASE)
    private val actionAllowRegex = Regex(ACTION_ALLOW_PATTERN, RegexOption.IGNORE_CASE)

    fun allowRank(text: String): Int {
        val t = text.trim()
        if (t.isEmpty() || t.length > 40) return -1
        if (allowOnceRegex.containsMatchIn(t)) return 0
        if (allowAlwaysRegex.containsMatchIn(t)) return 3
        if (allowRegex.containsMatchIn(t)) return 1
        if (detailsRegex.containsMatchIn(t)) return -1
        if (detailsPrefixRegex.containsMatchIn(t)) return -1
        if (navActionRegex.containsMatchIn(t)) return 4
        if (actionAllowRegex.containsMatchIn(t)) return 2
        return -1
    }

    fun isConnectorRead(text: String): Boolean {
        val lower = text.lowercase()
        return READ_VERBS.any { containsWord(lower, it) } &&
            SERVICE_NOUNS.any { containsWord(lower, it) } &&
            WRITE_VERBS.none { containsWord(lower, it) }
    }

    fun categoryFor(text: String): ApprovalCategory =
        if (isConnectorRead(text)) ApprovalCategory.CONNECTOR_READ else ApprovalCategory.ACTION

    internal fun containsWord(lower: String, needle: String): Boolean {
        var from = 0
        while (true) {
            val pos = lower.indexOf(needle, from)
            if (pos < 0) return false
            val end = pos + needle.length
            val beforeOk = pos == 0 || !lower[pos - 1].isLetterOrDigit()
            val afterOk = end >= lower.length || !lower[end].isLetterOrDigit()
            if (beforeOk && afterOk) return true
            from = pos + 1
        }
    }

    internal fun jsArray(values: List<String>): String =
        values.joinToString(prefix = "[", postfix = "]", separator = ",") { value ->
            "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        }
}
