package com.xianji.app.sync

/** 合并规则：每件物品、每个成员都以最后修改的为准。两台手机算出来的结果一致。 */
object SyncMerge {
    private val SAFE_PHOTO = Regex("[A-Za-z0-9_\\-]{1,64}\\.jpg")

    fun remoteWins(local: ItemDto?, remote: ItemDto): Boolean = when {
        local == null -> true
        remote.updatedAt != local.updatedAt -> remote.updatedAt > local.updatedAt
        // 同一毫秒改的：按内容排序决定，保证两边选的是同一个版本
        else -> remote.toString() > local.toString()
    }

    fun remoteWins(local: MemberDto?, remote: MemberDto): Boolean =
        local == null || remote.updatedAt > local.updatedAt

    /** 照片文件名只接受本应用生成的格式，防止对方传来「../」之类的路径。 */
    fun safePhotoName(name: String?): String? = name?.takeIf { SAFE_PHOTO.matches(it) }
}
