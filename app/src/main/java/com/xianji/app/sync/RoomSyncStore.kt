package com.xianji.app.sync

import androidx.room.withTransaction
import com.xianji.app.data.AppDatabase
import com.xianji.app.data.Category
import com.xianji.app.data.ChatMessage
import com.xianji.app.data.Item
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.Location
import com.xianji.app.data.Member
import com.xianji.app.data.PhotoStore
import java.io.File
import java.time.LocalDate

/** 用本机数据库实现 [SyncStore]。远端的改动直接写库，不会再触发一轮同步。 */
class RoomSyncStore(private val db: AppDatabase, private val photos: PhotoStore) : SyncStore {
    private val items = db.itemDao()
    private val members = db.memberDao()
    private val chat = db.chatDao()

    override suspend fun allItems(): List<ItemDto> = items.allForSync().map { it.toDto() }

    override suspend fun mergeItems(remote: List<ItemDto>): List<String> {
        val want = mutableListOf<String>()
        db.withTransaction {
            for (incoming in remote) {
                val r = incoming.copy(photo = SyncMerge.safePhotoName(incoming.photo))
                val local = items.getByUid(r.uid)
                if (!SyncMerge.remoteWins(local?.toDto(), r)) continue
                val merged = r.toItem(local)
                if (local == null) items.insert(merged) else items.update(merged)
                if (r.deleted) {
                    photos.delete(local?.photoPath)
                } else if (r.photo != null && !photos.fileFor(r.photo).isFile) {
                    want += r.photo
                }
            }
        }
        return want
    }

    override suspend fun allMembers(): List<MemberDto> = members.all().map { it.toDto() }

    override suspend fun mergeMembers(remote: List<MemberDto>): List<MemberDto> {
        val added = mutableListOf<MemberDto>()
        db.withTransaction {
            for (r in remote) {
                val local = members.get(r.id)
                if (SyncMerge.remoteWins(local?.toDto(), r)) {
                    members.upsert(r.toEntity())
                    if (local == null) added += r
                }
            }
        }
        return added
    }

    override suspend fun allMessages(): List<MessageDto> = chat.recentForSync().map { it.toDto() }

    override suspend fun mergeMessages(remote: List<MessageDto>): List<MessageDto> {
        val added = mutableListOf<MessageDto>()
        db.withTransaction {
            for (m in remote) {
                if (m.text.isBlank() || m.text.length > 2_000) continue
                if (chat.insert(m.toEntity()) != -1L) added += m
            }
        }
        return added.sortedBy { it.createdAt }
    }

    override fun readPhoto(name: String): ByteArray? = photos.read(name)
    override fun writePhoto(name: String, bytes: ByteArray) = photos.write(name, bytes)

    private fun ItemDto.toItem(local: Item?): Item {
        val expiryDate = LocalDate.ofEpochDay(expiry)
        val openedDate = opened?.let(LocalDate::ofEpochDay)
        val itemStatus = runCatching { ItemStatus.valueOf(status) }.getOrDefault(ItemStatus.ACTIVE)
        // 到期日、提醒设置都没变时，保留本机的提醒进度，避免重复提醒
        val sameReminder = local != null && local.expiryDate == expiryDate && local.remindDays == remindDays &&
            local.openedDate == openedDate && local.openedShelfDays == openedShelfDays && local.status == itemStatus
        return Item(
            id = local?.id ?: 0,
            uid = uid,
            name = name,
            category = runCatching { Category.valueOf(category) }.getOrDefault(Category.OTHER),
            location = runCatching { Location.valueOf(location) }.getOrDefault(Location.PANTRY),
            quantity = quantity,
            expiryDate = expiryDate,
            productionDate = production?.let(LocalDate::ofEpochDay),
            shelfLife = shelfLife,
            remindDays = remindDays,
            openedShelfDays = openedShelfDays,
            openedDate = openedDate,
            photoPath = photo?.let { photos.fileFor(it).absolutePath },
            addedBy = addedBy,
            createdAt = createdAt,
            status = itemStatus,
            handledAt = handledAt,
            handledBy = handledBy,
            notifiedStage = if (sameReminder) local!!.notifiedStage else 0,
            updatedAt = updatedAt,
            deleted = deleted,
        )
    }
}

fun Item.toDto() = ItemDto(
    uid = uid,
    name = name,
    category = category.name,
    location = location.name,
    quantity = quantity,
    expiry = expiryDate.toEpochDay(),
    production = productionDate?.toEpochDay(),
    shelfLife = shelfLife,
    remindDays = remindDays,
    openedShelfDays = openedShelfDays,
    opened = openedDate?.toEpochDay(),
    photo = photoPath?.let { File(it).name },
    addedBy = addedBy,
    createdAt = createdAt,
    status = status.name,
    handledAt = handledAt,
    handledBy = handledBy,
    updatedAt = updatedAt,
    deleted = deleted,
)

fun Member.toDto() = MemberDto(id, name, joinedAt, updatedAt)
fun MemberDto.toEntity() = Member(id, name, joinedAt, updatedAt)

fun ChatMessage.toDto() = MessageDto(uid, authorId, authorName, text, mentionIds, createdAt)
fun MessageDto.toEntity() = ChatMessage(
    uid = uid,
    authorId = authorId,
    authorName = authorName,
    text = text,
    mentions = mentions.filter { it.isNotBlank() && !it.contains(",") }.joinToString(","),
    createdAt = createdAt,
)
