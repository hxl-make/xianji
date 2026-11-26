package com.xianji.app.ui.family

import com.xianji.app.data.Category
import com.xianji.app.data.FamilyPrefs
import com.xianji.app.data.Item
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.Like
import com.xianji.app.data.Member
import com.xianji.app.ui.me.eaterOf

enum class FeedKind { ADDED, EATEN, USED, TOSSED, LIKED, JOINED }

data class FeedEvent(
    val key: String,
    val person: AvatarPerson,
    val kind: FeedKind,
    val target: String,
    val at: Long,
)

/** 每个成员一共添加过多少件没删除的物品。 */
fun memberAddedCounts(members: List<Member>, items: List<Item>, prefs: FamilyPrefs): Map<String, Int> {
    val counts = HashMap<String, Int>(members.size)
    for (item in items) {
        if (item.deleted) continue
        val memberId = when {
            prefs.myId.isNotEmpty() && prefs.isMe(item.addedBy) -> prefs.myId
            else -> members.firstOrNull { it.name == item.addedBy }?.id
        }
        if (memberId != null) counts[memberId] = (counts[memberId] ?: 0) + 1
    }
    return counts
}

/** 家庭动态时间线：汇总最近加入家庭、添加物品、吃完／用完／扔掉、点赞的事件。 */
fun buildFamilyFeed(
    members: List<Member>,
    items: List<Item>,
    likes: List<Like>,
    prefs: FamilyPrefs,
    limit: Int = 8,
): List<FeedEvent> {
    val events = ArrayList<FeedEvent>(members.size + items.size * 2 + likes.size)
    val ownerId = prefs.family?.ownerId
    for (m in members) {
        if (m.id != ownerId && m.joinedAt > 0) {
            events += FeedEvent(
                key = "join:${m.id}",
                person = m.toAvatarPerson(prefs.myId),
                kind = FeedKind.JOINED,
                target = prefs.family?.name.orEmpty(),
                at = m.joinedAt,
            )
        }
    }

    val liveItems = items.filter { !it.deleted }
    val itemByUid = liveItems.associateBy { it.uid }

    for (item in liveItems) {
        if (item.createdAt > 0) {
            events += FeedEvent(
                key = "add:${item.uid.ifEmpty { item.id.toString() }}",
                person = personByName(item.addedBy, members, prefs),
                kind = FeedKind.ADDED,
                target = item.displayName,
                at = item.createdAt,
            )
        }
        val handledAt = item.handledAt
        if (item.status != ItemStatus.ACTIVE && handledAt != null && handledAt > 0) {
            val handler = eaterOf(item, members, prefs) ?: personByName(item.addedBy, members, prefs)
            val kind = when {
                item.status == ItemStatus.DISCARDED -> FeedKind.TOSSED
                item.category == Category.FOOD || item.category == Category.DRINK -> FeedKind.EATEN
                else -> FeedKind.USED
            }
            events += FeedEvent(
                key = "handle:${item.uid.ifEmpty { item.id.toString() }}:$handledAt",
                person = handler,
                kind = kind,
                target = item.displayName,
                at = handledAt,
            )
        }
    }

    for (like in likes) {
        if (!like.liked || like.updatedAt <= 0) continue
        val item = itemByUid[like.itemUid] ?: continue
        events += FeedEvent(
            key = "like:${like.itemUid}:${like.memberId}",
            person = personByIdOrName(like.memberId, like.memberName, members, prefs),
            kind = FeedKind.LIKED,
            target = item.displayName,
            at = like.updatedAt,
        )
    }

    return events
        .sortedWith(compareByDescending<FeedEvent> { it.at }.thenBy { it.key })
        .take(limit)
}

private fun personByName(name: String, members: List<Member>, prefs: FamilyPrefs): AvatarPerson {
    if (prefs.isMe(name)) return AvatarPerson(prefs.displayName, prefs.myId, true, prefs.myAvatar)
    members.firstOrNull { it.name == name }?.let { return it.toAvatarPerson(prefs.myId) }
    return AvatarPerson(name, "name:$name", false, null)
}

private fun personByIdOrName(id: String, name: String, members: List<Member>, prefs: FamilyPrefs): AvatarPerson {
    if (id == prefs.myId) return AvatarPerson(prefs.displayName, prefs.myId, true, prefs.myAvatar)
    members.firstOrNull { it.id == id }?.let { return it.toAvatarPerson(prefs.myId) }
    return personByName(name, members, prefs)
}
