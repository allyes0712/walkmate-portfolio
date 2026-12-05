package com.example.chatagent.designsystem.theme

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.walkmate.R
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppTextSize(
    val storageId: String,
    val label: String,
    val multiplier: Float
) {
    VERY_SMALL("very_small", "매우 작게", 0.78f),
    SMALL("small", "작게", 0.90f),
    NORMAL("normal", "기본", 1.00f),
    LARGE("large", "크게", 1.18f),
    VERY_LARGE("very_large", "매우 크게", 1.35f);

    companion object {
        fun fromStorageId(id: String?): AppTextSize =
            entries.firstOrNull { it.storageId == id } ?: NORMAL
    }
}

/** Native TextView/Canvas counterpart of the Compose theme font. */
object AppFonts {
    private data class BundledFont(val resource: Int, val label: String, val previousAsset: String? = null)

    // 리소스 전환 전에는 asset 파일명이 설정 ID였으므로 같은 글꼴의 이전 이름도 함께 보관한다.
    private val resources = mapOf(
        "dunggeunmo.ttf" to BundledFont(R.font.dunggeunmo, "둥근모", "DungGeunMo.otf"),
        "gowun_batang_regular.ttf" to BundledFont(R.font.gowun_batang_regular, "고운바탕", "GowunBatang-Regular.ttf"),
        "pretendard_variable.ttf" to BundledFont(R.font.pretendard_variable, "Pretendard", "PretendardVariable.ttf"),
        "nn_basics.otf" to BundledFont(R.font.nn_basics, "NN Basics"),
        "ongeulip_park_dahyun.ttf" to BundledFont(R.font.ongeulip_park_dahyun, "온글잎 박다현체", "온글잎 박다현체.ttf"),
        "ongeulip_concon.ttf" to BundledFont(R.font.ongeulip_concon, "온글잎 콘콘체", "온글잎 콘콘체.ttf")
    )

    fun label(id: String): String = if (id.isEmpty()) "시스템 기본" else resources[id]?.label ?: id
    private val selection = MutableStateFlow("")
    val selected = selection.asStateFlow()
    private val textSizeSelection = MutableStateFlow(AppTextSize.NORMAL)
    val textSize = textSizeSelection.asStateFlow()
    private var initialized = false
    private var files: List<String> = emptyList()
    private val typefaces = mutableMapOf<String, Typeface>()
    private val families = mutableMapOf<String, FontFamily>()

    @Synchronized
    fun initialize(context: Context) {
        if (initialized) return
        files = resources.keys.toList()
        val preferences = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
        val saved = preferences.getString("font_asset", null)
        selection.value = resolveSelection(files, saved)
        textSizeSelection.value = resolveTextSize(preferences.getString("font_size", null))
        initialized = true
    }

    internal fun fontFiles(names: List<String>): List<String> = names.filter {
        it.endsWith(".ttf", true) || it.endsWith(".otf", true)
    }.sorted()

    internal fun resolveSelection(files: List<String>, saved: String?): String {
        if (saved.isNullOrEmpty() || saved in files) return saved.orEmpty()
        return files.firstOrNull { resources[it]?.previousAsset == saved }.orEmpty()
    }

    internal fun resolveTextSize(saved: String?): AppTextSize = AppTextSize.fromStorageId(saved)

    fun available(context: Context): List<String> {
        initialize(context)
        return files
    }

    @Synchronized
    fun select(context: Context, id: String): Boolean {
        initialize(context)
        val resolved = resolveSelection(files, id)
        if (id.isNotEmpty() && resolved.isEmpty()) return false
        if (runCatching { load(context, resolved) }.isFailure) return false
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit().putString("font_asset", resolved).apply()
        selection.value = resolved
        return true
    }

    @Synchronized
    fun selectTextSize(context: Context, size: AppTextSize) {
        initialize(context)
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
            .edit()
            .putString("font_size", size.storageId)
            .apply()
        textSizeSelection.value = size
    }

    private fun load(context: Context, id: String): Typeface = typefaces.getOrPut(id) {
        if (id.isEmpty()) Typeface.DEFAULT
        else requireNotNull(ResourcesCompat.getFont(context, resources.getValue(id).resource))
    }

    @Synchronized
    fun family(context: Context): FontFamily {
        initialize(context)
        return families.getOrPut(selection.value) { FontFamily(typeface(context)) }
    }

    @Synchronized
    fun typeface(context: Context, bold: Boolean = false): Typeface {
        initialize(context)
        val base = try { load(context, selection.value) } catch (error: Exception) {
            android.util.Log.w("AppFonts", "Cannot load font; using system font", error)
            Typeface.DEFAULT
        }
        return if (bold) Typeface.create(base, Typeface.BOLD) else base
    }
}
