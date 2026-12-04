package com.xianji.app.ui.edit

import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xianji.app.data.Category
import com.xianji.app.data.FamilyRepository
import com.xianji.app.data.Item
import com.xianji.app.data.ItemRepository
import com.xianji.app.data.Location
import com.xianji.app.data.MemberDao
import com.xianji.app.data.ME_PLACEHOLDER
import com.xianji.app.data.PhotoStore
import com.xianji.app.data.SettingsRepository
import com.xianji.app.domain.DateParser
import com.xianji.app.domain.DateSource
import com.xianji.app.domain.Dose
import com.xianji.app.domain.DoseUnit
import com.xianji.app.domain.FoodKind
import com.xianji.app.domain.Money
import com.xianji.app.domain.Nutrition
import com.xianji.app.domain.ParsedDates
import com.xianji.app.domain.RetakeOutcome
import com.xianji.app.domain.ScanOutcome
import com.xianji.app.domain.ShelfLife
import com.xianji.app.domain.ShelfUnit
import com.xianji.app.ui.family.AvatarPerson
import com.xianji.app.ui.family.toAvatarPerson
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class DateMode { EXPIRY, PRODUCTION }

data class EditState(
    val loaded: Boolean = false,
    val isNew: Boolean = true,
    val name: String = "",
    val category: Category = Category.FOOD,
    val location: Location = Category.FOOD.defaultLocation,
    val quantity: Int = 1,
    val dateMode: DateMode = DateMode.EXPIRY,
    val expiryDate: LocalDate? = null,
    val productionDate: LocalDate? = null,
    val shelfAmount: String = "",
    val shelfUnit: ShelfUnit = ShelfUnit.MONTH,
    val remindDays: Int = Category.FOOD.defaultRemindDays,
    val remindDefault: Int = Category.FOOD.defaultRemindDays,
    val timeLabel: String = "9:00",
    val openedEnabled: Boolean = false,
    val openedDays: Int = 30,
    val photoPath: String? = null,
    /** 识别结果；为空表示不是从拍照进来的。 */
    val scanResult: ParsedDates? = null,
    val scanFound: Boolean = false,
    /** 已确认/手动修改过日期后，换图若识别到新日期，提供一键「使用」建议而不直接覆盖。 */
    val suggestedScan: ParsedDates? = null,
    val saved: Boolean = false,
    /** 正在保存：保存按钮变灰，防止连点保存出重复物品。 */
    val saving: Boolean = false,
    /** 价格输入框的文字（元），见 [Money.parse]。 */
    val priceText: String = "",
    /** 营养按哪种食物算：为空按名称猜，[Nutrition.NONE] 表示不计。 */
    val food: String? = null,
    /** 每件净含量输入框的文字（克）。 */
    val gramsText: String = "",
    /** 吃药提醒（只有药品显示）。 */
    val doseEnabled: Boolean = false,
    val doseTimes: List<LocalTime> = Dose.defaultTimes(3),
    /** 剂量输入框的文字，见 [Dose.cleanAmount]。 */
    val doseAmount: String = "1",
    val doseUnit: DoseUnit = DoseUnit.TABLET,
    /** 谁吃这个药（成员 id），默认自己。 */
    val doseFor: String = "",
    /** 可以选谁吃：自己在前，然后是家人；没加入家庭时只有自己。 */
    val people: List<AvatarPerson> = emptyList(),
) {
    val shelfLife: ShelfLife? get() = shelfAmount.toIntOrNull()?.takeIf { it > 0 }?.let { ShelfLife(it, shelfUnit) }

    /** 营养算得上的类别（食品、饮品）才显示营养种类和净含量。 */
    val edible: Boolean get() = category == Category.FOOD || category == Category.DRINK

    /** 现在按哪种食物算营养（手选的或按名称猜的）；不计或认不出为空。 */
    val foodKind: FoodKind? get() = when (food) {
        null -> Nutrition.guess(name)
        Nutrition.NONE -> null
        else -> FoodKind.entries.firstOrNull { it.name == food }
    }

    val computedExpiry: LocalDate? get() = when (dateMode) {
        DateMode.EXPIRY -> expiryDate
        DateMode.PRODUCTION -> productionDate?.let { p -> shelfLife?.expiryFrom(p) }
    }

    val canSave: Boolean get() = loaded && !saving && !saved && name.isNotBlank() && computedExpiry != null
}

class EditViewModel(
    private val items: ItemRepository,
    private val settings: SettingsRepository,
    private val family: FamilyRepository,
    private val photos: PhotoStore,
    private val members: MemberDao,
    pending: ScanOutcome?,
    itemId: Long?,
) : ViewModel() {
    private val _state = MutableStateFlow(EditState())
    val state: StateFlow<EditState> = _state.asStateFlow()

    private var original: Item? = null
    private var initial: EditState? = null
    private var myName = ME_PLACEHOLDER
    private var myId = ""
    private var remindTouched = false
    private var locationTouched = false
    private var dateTouched = false
    private var openedTouched = false
    private var bestScan: ParsedDates? = null
    private var defaults: Map<Category, Int> = Category.entries.associateWith { it.defaultRemindDays }

    /** 这次新拍的照片；没保存就离开时要删掉。 */
    private val newPhotos = mutableListOf<String>()

    init {
        pending?.photoPath?.let(newPhotos::add)
        viewModelScope.launch {
            val s = settings.current()
            defaults = s.remindDays
            val me = family.current()
            myName = me.displayName
            myId = me.myId
            val people = buildList {
                add(AvatarPerson(me.displayName, me.myId, true, me.myAvatar))
                if (me.family != null) members.all().filter { it.id != me.myId }.forEach { add(it.toAvatarPerson(me.myId)) }
            }
            val existing = itemId?.let { items.get(it) }
            val loaded = if (existing != null) {
                original = existing
                remindTouched = true
                locationTouched = true
                dateTouched = true
                openedTouched = true
                existing.toState(defaults.getValue(existing.category), s.timeLabel)
            } else {
                bestScan = pending?.parsed
                val base = EditState(loaded = true, remindDays = defaults.getValue(Category.FOOD), remindDefault = defaults.getValue(Category.FOOD), timeLabel = s.timeLabel)
                if (pending != null) base.withScan(pending) else base
            }
            _state.value = loaded.copy(people = people, doseFor = loaded.doseFor.ifEmpty { me.myId })
            initial = _state.value
        }
    }

    /** 和刚打开时相比，有没有改过东西（返回时用来决定要不要问「放弃修改？」）。 */
    fun hasChanges(): Boolean {
        val i = initial ?: return false
        return _state.value.copy(saving = false, saved = false, suggestedScan = null) != i
    }

    fun setName(value: String) = _state.update { it.copy(name = value.take(40)) }

    fun setCategory(value: Category) = _state.update {
        val remindDefault = defaults.getValue(value)
        it.copy(
            category = value,
            location = if (locationTouched) it.location else value.defaultLocation,
            remindDays = if (remindTouched) it.remindDays else remindDefault,
            remindDefault = remindDefault,
        )
    }

    fun setLocation(value: Location) {
        locationTouched = true
        _state.update { it.copy(location = value) }
    }

    fun changeQuantity(delta: Int) = _state.update { it.copy(quantity = (it.quantity + delta).coerceIn(1, 99)) }
    fun setDateMode(value: DateMode) {
        dateTouched = true
        _state.update { it.copy(dateMode = value, suggestedScan = null) }
    }
    fun setExpiry(value: LocalDate) {
        dateTouched = true
        _state.update { it.copy(expiryDate = value, suggestedScan = null) }
    }
    fun setProduction(value: LocalDate) {
        dateTouched = true
        _state.update { it.copy(productionDate = value, suggestedScan = null) }
    }
    fun setShelfAmount(value: String) {
        dateTouched = true
        _state.update { it.copy(shelfAmount = value.filter(Char::isDigit).take(4), suggestedScan = null) }
    }
    fun setShelfUnit(value: ShelfUnit) {
        dateTouched = true
        _state.update { it.copy(shelfUnit = value, suggestedScan = null) }
    }

    fun setRemind(days: Int) {
        remindTouched = true
        _state.update { it.copy(remindDays = days) }
    }

    fun setOpenedEnabled(value: Boolean) {
        openedTouched = true
        _state.update { it.copy(openedEnabled = value) }
    }
    fun setOpenedDays(value: Int) {
        openedTouched = true
        _state.update { it.copy(openedDays = value) }
    }
    fun setPrice(value: String) = _state.update { it.copy(priceText = Money.cleanInput(value)) }
    fun setFood(value: String?) = _state.update { it.copy(food = value) }
    fun setGrams(value: String) = _state.update { it.copy(gramsText = value.filter(Char::isDigit).take(5)) }

    fun setDoseEnabled(value: Boolean) = _state.update { it.copy(doseEnabled = value) }
    fun setDoseCount(count: Int) = _state.update { it.copy(doseTimes = Dose.resize(it.doseTimes, count)) }
    fun setDoseAmount(value: String) = _state.update { it.copy(doseAmount = Dose.cleanAmount(value)) }
    fun setDoseUnit(value: DoseUnit) = _state.update { it.copy(doseUnit = value) }
    fun setDoseFor(memberId: String) = _state.update { it.copy(doseFor = memberId) }

    /** 改了第 [index] 个时间；和别的时间重了就合成一个。 */
    fun setDoseTime(index: Int, time: LocalTime) = _state.update { s ->
        val times = s.doseTimes.toMutableList().also { if (index in it.indices) it[index] = time }
        s.copy(doseTimes = times.distinct().sorted())
    }

    fun applyRetake(retake: RetakeOutcome) {
        retake.scan.photoPath?.let { newPhotos += it }
        val incoming = retake.scan.parsed
        _state.update { current ->
            val withPhoto = if (retake.scan.photoPath != null) current.copy(photoPath = retake.scan.photoPath) else current
            if (retake.rescanDate) {
                dateTouched = false
                val best = DateParser.pickBest(bestScan, incoming)
                bestScan = best
                if (best != null && (best.hasAnything || best.openedDays != null)) {
                    withPhoto.applyParsed(best, applyOpened = !openedTouched).copy(suggestedScan = null)
                } else {
                    withPhoto.copy(scanResult = ParsedDates(), scanFound = false, suggestedScan = null)
                }
            } else if (!dateTouched || withPhoto.computedExpiry == null) {
                val best = DateParser.pickBest(bestScan, incoming)
                bestScan = best
                if (best != null && (best.hasAnything || best.openedDays != null)) {
                    withPhoto.applyParsed(best, applyOpened = !openedTouched).copy(suggestedScan = null)
                } else {
                    withPhoto
                }
            } else {
                bestScan = DateParser.pickBest(bestScan, incoming)
                val differentDate = incoming != null && incoming.hasDate && (
                    (incoming.expiry != null && incoming.expiry != withPhoto.computedExpiry) ||
                        (incoming.expiry == null && incoming.production != null && incoming.production != withPhoto.productionDate)
                    )
                val applyNewOpened = !openedTouched && !withPhoto.openedEnabled && incoming?.openedDays != null
                withPhoto.copy(
                    suggestedScan = if (differentDate) incoming else null,
                    openedEnabled = if (applyNewOpened) true else withPhoto.openedEnabled,
                    openedDays = if (applyNewOpened) incoming!!.openedDays!! else withPhoto.openedDays,
                )
            }
        }
    }

    fun applySuggestedScan() {
        val suggested = _state.value.suggestedScan ?: return
        bestScan = suggested
        dateTouched = false
        _state.update { it.applyParsed(suggested, applyOpened = !openedTouched).copy(suggestedScan = null) }
    }

    fun dismissSuggestedScan() = _state.update { it.copy(suggestedScan = null) }

    fun save() {
        val s = _state.value
        if (!s.canSave) return
        val expiry = s.computedExpiry ?: return
        // 先同步标记「正在保存」，再启动协程：连点时第二次点击会被 canSave 挡住
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                val base = original
                val opened = if (s.openedEnabled) s.openedDays else null
                val unchanged = base != null && base.expiryDate == expiry && base.remindDays == s.remindDays && base.openedShelfDays == opened
                val dose = s.category == Category.MEDICINE && s.doseEnabled && s.doseTimes.isNotEmpty()
                val item = Item(
                    id = base?.id ?: 0,
                    uid = base?.uid ?: "",
                    name = s.name.trim(),
                    category = s.category,
                    location = s.location,
                    quantity = s.quantity,
                    expiryDate = expiry,
                    productionDate = s.productionDate?.takeIf { !it.isAfter(expiry) },
                    shelfLife = s.shelfLife?.label,
                    remindDays = s.remindDays,
                    openedShelfDays = opened,
                    openedDate = if (opened != null) base?.openedDate else null,
                    photoPath = s.photoPath,
                    addedBy = base?.addedBy ?: myName,
                    createdAt = base?.createdAt ?: System.currentTimeMillis(),
                    status = base?.status ?: com.xianji.app.data.ItemStatus.ACTIVE,
                    handledAt = base?.handledAt,
                    handledBy = base?.handledBy,
                    notifiedStage = if (unchanged) base!!.notifiedStage else 0,
                    priceCents = Money.parse(s.priceText),
                    food = s.food,
                    grams = s.gramsText.toIntOrNull()?.takeIf { it > 0 },
                    doseTimes = if (dose) Dose.formatTimes(s.doseTimes) else null,
                    doseAmount = if (dose) s.doseAmount.trimEnd('.').ifEmpty { "1" } else null,
                    doseUnit = if (dose) s.doseUnit.name else null,
                    doseFor = if (dose) s.doseFor.ifEmpty { myId } else null,
                    handledById = base?.handledById,
                )
                items.save(item)
                base?.photoPath?.takeIf { it != s.photoPath }?.let(photos::delete)
                newPhotos.filter { it != s.photoPath }.forEach(photos::delete)
                newPhotos.clear()
                _state.update { it.copy(saving = false, saved = true) }
            } catch (e: SQLiteException) {
                // 本机空间不足等数据库错误可在原表单重试；照片仍由当前草稿持有。
                Log.e("EditViewModel", "Could not save item", e)
                _state.update { it.copy(saving = false) }
            }
        }
    }

    override fun onCleared() {
        if (!_state.value.saved) newPhotos.forEach(photos::delete)
    }

    private fun EditState.withScan(scan: ScanOutcome): EditState {
        val p = scan.parsed
        val withPhoto = copy(photoPath = scan.photoPath)
        return if (p == null) {
            withPhoto.copy(scanFound = false, scanResult = ParsedDates())
        } else {
            withPhoto.applyParsed(p, applyOpened = true)
        }
    }

    private fun EditState.applyParsed(p: ParsedDates, applyOpened: Boolean): EditState {
        val hasDateOrShelf = p.hasAnything
        val fromProduction = p.source == DateSource.COMPUTED || p.source == DateSource.PRODUCTION_ONLY || (p.expiry == null && p.shelfLife != null)
        val base = if (hasDateOrShelf) {
            copy(
                dateMode = if (fromProduction) DateMode.PRODUCTION else DateMode.EXPIRY,
                expiryDate = p.expiry,
                productionDate = p.production,
                shelfAmount = p.shelfLife?.amount?.toString() ?: "",
                shelfUnit = p.shelfLife?.unit ?: ShelfUnit.MONTH,
            )
        } else {
            this
        }
        return base.copy(
            scanResult = p,
            scanFound = p.hasDate,
            openedEnabled = if (applyOpened && p.openedDays != null) true else base.openedEnabled,
            openedDays = if (applyOpened && p.openedDays != null) p.openedDays else base.openedDays,
        )
    }

    private fun Item.toState(remindDefault: Int, timeLabel: String): EditState {
        val shelf = ShelfLife.fromLabel(shelfLife)
        val fromProduction = productionDate != null && shelf != null && shelf.expiryFrom(productionDate) == expiryDate
        return EditState(
            loaded = true,
            isNew = false,
            name = name,
            category = category,
            location = location,
            quantity = quantity,
            dateMode = if (fromProduction) DateMode.PRODUCTION else DateMode.EXPIRY,
            expiryDate = expiryDate,
            productionDate = productionDate,
            shelfAmount = shelf?.amount?.toString() ?: "",
            shelfUnit = shelf?.unit ?: ShelfUnit.MONTH,
            remindDays = remindDays,
            remindDefault = remindDefault,
            timeLabel = timeLabel,
            openedEnabled = openedShelfDays != null,
            openedDays = openedShelfDays ?: 30,
            photoPath = photoPath,
            priceText = Money.inputText(priceCents),
            food = food,
            gramsText = grams?.toString() ?: "",
            doseEnabled = Dose.parseTimes(doseTimes).isNotEmpty(),
            doseTimes = Dose.parseTimes(doseTimes).ifEmpty { Dose.defaultTimes(3) },
            doseAmount = doseAmount ?: "1",
            doseUnit = DoseUnit.of(doseUnit),
            doseFor = doseFor ?: "",
        )
    }
}
