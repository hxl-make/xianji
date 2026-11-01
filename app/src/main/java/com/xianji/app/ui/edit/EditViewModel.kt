package com.xianji.app.ui.edit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xianji.app.data.Category
import com.xianji.app.data.FamilyRepository
import com.xianji.app.data.Item
import com.xianji.app.data.ItemRepository
import com.xianji.app.data.Location
import com.xianji.app.data.PhotoStore
import com.xianji.app.data.SettingsRepository
import com.xianji.app.domain.DateSource
import com.xianji.app.domain.ScanOutcome
import com.xianji.app.domain.ShelfLife
import com.xianji.app.domain.ShelfUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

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
    /** 识别结果的说明；为空表示不是从拍照进来的。 */
    val scanNote: String? = null,
    val scanFound: Boolean = false,
    val saved: Boolean = false,
) {
    val shelfLife: ShelfLife? get() = shelfAmount.toIntOrNull()?.takeIf { it > 0 }?.let { ShelfLife(it, shelfUnit) }

    val computedExpiry: LocalDate? get() = when (dateMode) {
        DateMode.EXPIRY -> expiryDate
        DateMode.PRODUCTION -> productionDate?.let { p -> shelfLife?.expiryFrom(p) }
    }

    val canSave: Boolean get() = loaded && name.isNotBlank() && computedExpiry != null
}

class EditViewModel(
    private val items: ItemRepository,
    private val settings: SettingsRepository,
    private val family: FamilyRepository,
    private val photos: PhotoStore,
    pending: ScanOutcome?,
    itemId: Long?,
) : ViewModel() {
    private val _state = MutableStateFlow(EditState())
    val state: StateFlow<EditState> = _state.asStateFlow()

    private var original: Item? = null
    private var myName = "我"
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
            myName = family.current().displayName
            val existing = itemId?.let { items.get(it) }
            _state.value = if (existing != null) {
                original = existing
                remindTouched = true
                locationTouched = true
                existing.toState(defaults.getValue(existing.category), s.timeLabel)
            } else {
                val base = EditState(loaded = true, remindDays = defaults.getValue(Category.FOOD), remindDefault = defaults.getValue(Category.FOOD), timeLabel = s.timeLabel)
                if (pending != null) base.withScan(pending) else base
            }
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
    fun setDateMode(value: DateMode) = _state.update { it.copy(dateMode = value) }
    fun setExpiry(value: LocalDate) = _state.update { it.copy(expiryDate = value) }
    fun setProduction(value: LocalDate) = _state.update { it.copy(productionDate = value) }
    fun setShelfAmount(value: String) = _state.update { it.copy(shelfAmount = value.filter(Char::isDigit).take(4)) }
    fun setShelfUnit(value: ShelfUnit) = _state.update { it.copy(shelfUnit = value) }

    fun setRemind(days: Int) {
        remindTouched = true
        _state.update { it.copy(remindDays = days) }
    }

    fun setOpenedEnabled(value: Boolean) = _state.update { it.copy(openedEnabled = value) }
    fun setOpenedDays(value: Int) = _state.update { it.copy(openedDays = value) }

    fun setPhoto(path: String) {
        newPhotos += path
        _state.update { it.copy(photoPath = path) }
    }

    fun save() {
        val s = _state.value
        val expiry = s.computedExpiry ?: return
        if (!s.canSave) return
        viewModelScope.launch {
            val base = original
            val opened = if (s.openedEnabled) s.openedDays else null
            val unchanged = base != null && base.expiryDate == expiry && base.remindDays == s.remindDays && base.openedShelfDays == opened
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

    private fun EditState.withScan(scan: ScanOutcome): EditState {
        val p = scan.parsed
        val withPhoto = copy(photoPath = scan.photoPath, scanFound = p?.hasAnything == true, scanNote = p?.explanation ?: "没有识别到日期")
        if (p == null) return withPhoto
        val fromProduction = p.source == DateSource.COMPUTED || p.source == DateSource.PRODUCTION_ONLY
        return withPhoto.copy(
            dateMode = if (fromProduction) DateMode.PRODUCTION else DateMode.EXPIRY,
            expiryDate = p.expiry,
            productionDate = p.production,
            shelfAmount = p.shelfLife?.amount?.toString() ?: "",
            shelfUnit = p.shelfLife?.unit ?: ShelfUnit.MONTH,
            openedEnabled = p.openedDays != null,
            openedDays = p.openedDays ?: 30,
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
        )
    }
}
