package com.xianji.app.ui.edit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xianji.app.R
import com.xianji.app.data.Category
import com.xianji.app.data.FamilyRepository
import com.xianji.app.data.Item
import com.xianji.app.data.ItemRepository
import com.xianji.app.data.Location
import com.xianji.app.data.MemberDao
import com.xianji.app.data.ME_PLACEHOLDER
import com.xianji.app.data.PhotoStore
import com.xianji.app.data.SettingsRepository
import com.xianji.app.domain.Dose
import com.xianji.app.domain.DoseUnit
import com.xianji.app.domain.FoodKind
import com.xianji.app.domain.Money
import com.xianji.app.domain.Nutrition
import com.xianji.app.domain.ParsedDates
import com.xianji.app.domain.ScanOutcome
import com.xianji.app.ui.family.AvatarPerson
import com.xianji.app.ui.family.toAvatarPerson
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class RequiredField(val label: Int) {
    EXPIRY(R.string.edit_best_before_date),
    NAME(R.string.edit_name),
}

data class EditState(
    val loaded: Boolean = false,
    val isNew: Boolean = true,
    val name: String = "",
    val category: Category = Category.FOOD,
    val location: Location = Category.FOOD.defaultLocation,
    val quantity: Int = 1,
    val expiryDate: LocalDate? = null,
    val productionDate: LocalDate? = null,
    val remindDays: Int = Category.FOOD.defaultRemindDays,
    val remindDefault: Int = Category.FOOD.defaultRemindDays,
    val timeLabel: String = "9:00",
    val openedEnabled: Boolean = false,
    val openedDays: Int = 30,
    val photoPath: String? = null,
    /** 识别结果；为空表示不是从拍照进来的。 */
    val scanResult: ParsedDates? = null,
    val scanFound: Boolean = false,
    val saved: Boolean = false,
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
    /** 营养算得上的类别（食品、饮品）才显示营养种类和净含量。 */
    val edible: Boolean get() = category == Category.FOOD || category == Category.DRINK

    /** 现在按哪种食物算营养（手选的或按名称猜的）；不计或认不出为空。 */
    val foodKind: FoodKind? get() = when (food) {
        null -> Nutrition.guess(name)
        Nutrition.NONE -> null
        else -> FoodKind.entries.firstOrNull { it.name == food }
    }

    val invalidDateOrder: Boolean get() = productionDate != null && expiryDate != null && productionDate > expiryDate

    internal val missingFields: List<RequiredField> get() = buildList {
        if (expiryDate == null) add(RequiredField.EXPIRY)
        if (name.isBlank()) add(RequiredField.NAME)
    }

    val canSave: Boolean get() = loaded && missingFields.isEmpty() && !invalidDateOrder

    internal fun withScan(scan: ScanOutcome): EditState {
        val p = scan.parsed ?: ParsedDates()
        return copy(
            photoPath = scan.photoPath,
            scanFound = p.expiry != null || p.production != null,
            scanResult = p,
            expiryDate = p.expiry,
            productionDate = p.production,
            openedEnabled = p.openedDays != null,
            openedDays = p.openedDays ?: 30,
        )
    }

    /** 详情仍可显示包装上的原时长；手改日期后不沿用旧标签。 */
    internal fun shelfLifeForSave(original: Item?): String? {
        if (original != null) {
            return original.shelfLife?.takeIf { original.productionDate == productionDate && original.expiryDate == expiryDate }
        }
        return scanResult?.takeIf { it.production == productionDate && it.expiry == expiryDate }?.shelfLife?.label
    }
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
    private var myName = ME_PLACEHOLDER
    private var myId = ""
    private var remindTouched = false
    private var locationTouched = false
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
                existing.toEditState(defaults.getValue(existing.category), s.timeLabel)
            } else {
                val base = EditState(loaded = true, remindDays = defaults.getValue(Category.FOOD), remindDefault = defaults.getValue(Category.FOOD), timeLabel = s.timeLabel)
                if (pending != null) base.withScan(pending) else base
            }
            _state.value = loaded.copy(people = people, doseFor = loaded.doseFor.ifEmpty { me.myId })
        }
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
    fun setExpiry(value: LocalDate) = _state.update { it.copy(expiryDate = value) }
    fun setProduction(value: LocalDate?) = _state.update { it.copy(productionDate = value) }

    fun setRemind(days: Int) {
        remindTouched = true
        _state.update { it.copy(remindDays = days) }
    }

    fun setOpenedEnabled(value: Boolean) = _state.update { it.copy(openedEnabled = value) }
    fun setOpenedDays(value: Int) = _state.update { it.copy(openedDays = value) }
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

    fun setPhoto(path: String) {
        newPhotos += path
        _state.update { it.copy(photoPath = path) }
    }

    fun save() {
        val s = _state.value
        val expiry = s.expiryDate ?: return
        if (!s.canSave) return
        viewModelScope.launch {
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
                productionDate = s.productionDate,
                shelfLife = s.shelfLifeForSave(base),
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
            _state.update { it.copy(saved = true) }
        }
    }

    override fun onCleared() {
        if (!_state.value.saved) newPhotos.forEach(photos::delete)
    }
}

internal fun Item.toEditState(remindDefault: Int, timeLabel: String) = EditState(
    loaded = true,
    isNew = false,
    name = name,
    category = category,
    location = location,
    quantity = quantity,
    expiryDate = expiryDate,
    productionDate = productionDate,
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
