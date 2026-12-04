package com.xianji.app.sync

import androidx.room.withTransaction
import com.xianji.app.data.AppDatabase
import com.xianji.app.data.Category
import com.xianji.app.data.ChatMessage
import com.xianji.app.data.FamilyRepository
import com.xianji.app.data.Item
import com.xianji.app.data.Like
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.Location
import com.xianji.app.data.Member
import com.xianji.app.data.PhotoStore
import com.xianji.app.data.SyncClock
import kotlinx.coroutines.flow.first
import java.io.File
import java.time.LocalDate

/**
 * 用本机数据库实现 [SyncStore]。远端的改动直接写库，不会再触发一轮同步。
 * 收到的修改时间都告诉 [clock]，本机之后的修改时间一定比它们大（见 [SyncClock]）。
 */
class RoomSyncStore(
    private val db: AppDatabase,
    private val photos: PhotoStore,
    private val family: FamilyRepository,
    private val clock: SyncClock,
) : SyncStore {
    private val items = db.itemDao()
    private val members = db.memberDao()
    private val chat = db.chatDao()
    private val likes = db.likeDao()

    override suspend fun allItems(): List<ItemDto> = items.allForSync().map { it.toDto() }

    override suspend fun mergeItems(remote: List<ItemDto>): List<String> {
        val want = mutableListOf<String>()
        val obsoletePhotos = mutableSetOf<String>()
        db.withTransaction {
            for (incoming in remote) {
                val local = items.getByUid(incoming.uid)
                val localDto = local?.toDto()
                val r = SyncMerge.keepNewFields(incoming.copy(photo = SyncMerge.safePhotoName(incoming.photo)), localDto)
                val kept = if (SyncMerge.remoteWins(localDto, r)) {
                    val merged = r.toItem(local)
                    if (local == null) items.insert(merged) else items.update(merged)
                    if (r.deleted) local?.photoPath?.let(obsoletePhotos::add)
                    r
                } else localDto
                // 元数据可能早已存好，照片还没传完；每轮都补查保留下来的版本。
                val photo = kept?.takeUnless { it.deleted }?.photo
                if (photo != null && !photos.fileFor(photo).isFile) want += photo
            }
        }
        remote.maxOfOrNull { it.updatedAt }?.let { clock.observe(it) }
        deleteUnreferencedPhotos(obsoletePhotos)
        return want
    }

    override suspend fun allMembers(): List<MemberDto> = members.all().map { it.toDto() }

    override suspend fun mergeMembers(remote: List<MemberDto>): List<MemberDto> {
        val added = mutableListOf<MemberDto>()
        val obsoletePhotos = mutableSetOf<String>()
        db.withTransaction {
            for (incoming in remote) {
                val r = incoming.copy(avatar = SyncMerge.safePhotoName(incoming.avatar))
                val local = members.get(r.id)
                if (SyncMerge.remoteWins(local?.toDto(), r)) {
                    members.upsert(r.toEntity())
                    if (local == null) added += r
                    if (local?.avatar != null && local.avatar != r.avatar) obsoletePhotos += photos.fileFor(local.avatar).path
                }
            }
        }
        remote.maxOfOrNull { it.updatedAt }?.let { clock.observe(it) }
        deleteUnreferencedPhotos(obsoletePhotos)
        return added
    }

    /** 文件不能随数据库回滚；只在提交成功后清理，并保留仍被其他记录或本机头像引用的文件。 */
    private suspend fun deleteUnreferencedPhotos(candidates: Set<String>) {
        if (candidates.isEmpty()) return
        val myAvatar = family.prefs.first().myAvatar
        // 原合并已提交；检查与清理期间，避免另一笔 Room 写入重新引用这张图。
        db.withTransaction {
            val used = items.referencedPhotoPaths().mapTo(mutableSetOf()) { File(it).name }
            members.all().mapNotNullTo(used) { it.avatar }
            myAvatar?.let(used::add)
            candidates.filter { File(it).name !in used }.forEach(photos::delete)
        }
    }

    override suspend fun missingAvatars(): List<String> =
        members.all().mapNotNull { it.avatar }.filter { !photos.fileFor(it).isFile }

    override suspend fun allMessages(): List<MessageDto> = chat.recentForSync().map { it.toDto() }

    override suspend fun messagesForBackup(): List<MessageDto> = chat.allForBackup().map { it.toDto() }

    override suspend fun mergeMessages(remote: List<MessageDto>): List<MessageDto> {
        val added = mutableListOf<MessageDto>()
        db.withTransaction {
            for (m in remote) {
                if (m.text.isBlank() || m.text.length > 2_000 || (m.content?.length ?: 0) > 20_000) continue
                if (chat.insert(m.toEntity()) != -1L) {
                    added += m
                } else if (m.content != null) {
                    // 同一份月度汇报两台手机各生成了一条，全家都留同一条
                    val local = chat.getByUid(m.uid)
                    if (local != null && SyncMerge.reportWins(local.toDto(), m)) chat.update(m.toEntity().copy(id = local.id))
                }
            }
        }
        return added.sortedBy { it.createdAt }
    }

    override suspend fun household(): HouseholdDto? = family.household()
    override suspend fun mergeHousehold(remote: HouseholdDto?) {
        if (remote != null) {
            clock.observe(remote.updatedAt)
            family.mergeHousehold(remote)
        }
    }

    override suspend fun allLikes(): List<LikeDto> = likes.all().map { it.toDto() }

    override suspend fun mergeLikes(remote: List<LikeDto>): List<LikeDto> {
        val added = mutableListOf<LikeDto>()
        db.withTransaction {
            for (r in remote) {
                if (r.itemUid.length > 64 || r.memberId.length > 64 || r.memberName.length > 40) continue
                val local = likes.get(r.itemUid, r.memberId)?.toDto()
                if (!SyncMerge.remoteWins(local, r)) continue
                likes.upsert(r.toEntity())
                if (r.liked && local?.liked != true) added += r
            }
        }
        remote.maxOfOrNull { it.updatedAt }?.let { clock.observe(it) }
        return added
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
            priceCents = priceCents?.takeIf { it > 0 },
            food = food,
            grams = grams?.takeIf { it > 0 },
            doseTimes = doseTimes?.take(64),
            doseAmount = doseAmount?.take(8),
            doseUnit = doseUnit,
            doseFor = doseFor,
            handledById = handledById,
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
    priceCents = priceCents,
    food = food,
    grams = grams,
    doseTimes = doseTimes,
    doseAmount = doseAmount,
    doseUnit = doseUnit,
    doseFor = doseFor,
    handledById = handledById,
    fields = ItemDto.FIELDS,
)

fun Member.toDto() = MemberDto(id, name, joinedAt, updatedAt, avatar)
fun MemberDto.toEntity() = Member(id, name, joinedAt, updatedAt, avatar)

fun ChatMessage.toDto() = MessageDto(uid, authorId, authorName, text, mentionIds, createdAt, content)
fun MessageDto.toEntity() = ChatMessage(
    uid = uid,
    authorId = authorId,
    authorName = authorName,
    text = text,
    mentions = mentions.filter { it.isNotBlank() && !it.contains(",") }.joinToString(","),
    createdAt = createdAt,
    content = content,
)

fun Like.toDto() = LikeDto(itemUid, memberId, memberName, liked, updatedAt)
fun LikeDto.toEntity() = Like(itemUid, memberId, memberName, liked, updatedAt)
