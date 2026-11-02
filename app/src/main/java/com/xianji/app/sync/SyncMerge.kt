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

    /**
     * 同一个时间戳时，带头像的那份胜出：旧版本的手机转手过来的成员记录会丢掉头像，
     * 时间戳却一样，不能让它挡住（或覆盖掉）真正的头像。
     */
    fun remoteWins(local: MemberDto?, remote: MemberDto): Boolean = when {
        local == null -> true
        remote.updatedAt != local.updatedAt -> remote.updatedAt > local.updatedAt
        else -> local.avatar == null && remote.avatar != null
    }

    /**
     * 旧版本发来的物品不带它不认识的字段（[ItemDto.fields] < 2 没有价格、营养种类和净含量，
     * < 3 没有吃药提醒和处理人 id），用本机的值补上，家人用旧版本改东西时这些不会被冲掉。
     * 处理人 id 只在处理人没换时保留：旧版本把东西标成别人吃完的，旧的 id 就不对了。
     */
    fun keepNewFields(remote: ItemDto, local: ItemDto?): ItemDto {
        if (local == null || remote.fields >= ItemDto.FIELDS) return remote
        var r = remote
        if (remote.fields < 2) r = r.copy(priceCents = local.priceCents, food = local.food, grams = local.grams)
        if (remote.fields < 3) {
            r = r.copy(
                doseTimes = local.doseTimes, doseAmount = local.doseAmount, doseUnit = local.doseUnit, doseFor = local.doseFor,
                handledById = local.handledById.takeIf { remote.handledBy == local.handledBy && remote.handledAt == local.handledAt },
            )
        }
        return r
    }

    /** 点赞：每人每件物品一条，以后改的为准。 */
    fun remoteWins(local: LikeDto?, remote: LikeDto): Boolean = when {
        local == null -> true
        remote.updatedAt != local.updatedAt -> remote.updatedAt > local.updatedAt
        else -> remote.toString() > local.toString()
    }

    /**
     * 同一个月的汇报（uid 一样）可能被两台手机各生成了一条：都留最早生成的那条，
     * 同一时刻的按内容排序，两边选的一样。
     */
    fun reportWins(local: MessageDto, remote: MessageDto): Boolean = when {
        remote.createdAt != local.createdAt -> remote.createdAt < local.createdAt
        else -> remote.toString() < local.toString()
    }

    fun remoteWins(local: HouseholdDto?, remote: HouseholdDto): Boolean = local == null || remote.updatedAt > local.updatedAt

    /** 照片文件名只接受本应用生成的格式，防止对方传来「../」之类的路径。 */
    fun safePhotoName(name: String?): String? = name?.takeIf { SAFE_PHOTO.matches(it) }
}
