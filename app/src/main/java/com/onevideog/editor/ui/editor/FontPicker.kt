package com.onevideog.editor.ui.editor

import android.content.Context
import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.onevideog.editor.R
import com.onevideog.editor.editor.FontCatalog
import com.onevideog.editor.editor.FontImportResult
import com.onevideog.editor.editor.FontImportRules
import com.onevideog.editor.editor.FontImporter
import com.onevideog.editor.editor.FontTypefaces
import com.onevideog.editor.ui.theme.FlameSheet
import com.onevideog.editor.ui.theme.PosterOrange
import com.onevideog.editor.ui.theme.PosterPaper
import com.onevideog.editor.ui.theme.clickableNoRipple

/**
 * v0.12.2 (RONDA 5, PONTO 8 — «Selector: pesquisa, categorias, recentes,
 * favoritos e pré-visualização em grelha, com o visual do Flame Editor»):
 * the font picker sheet — a glass sheet ([FlameSheet]) with a search field,
 * category chips, the recents row, a favourites filter, a grid of tiles
 * previewed IN each font («Aa» + the name), and the import action
 * (.ttf / .otf / .zip through [FontImporter]). Selecting writes the id
 * through [onPick] and records a «recente».
 */
@Composable
internal fun FontPickerSheet(
    selectedId: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { FontPreferences(context) }
    var recents by remember { mutableStateOf(prefs.recents()) }
    var favorites by remember { mutableStateOf(prefs.favorites()) }
    var imported by remember { mutableStateOf(FontTypefaces.importedIds()) }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<FontCatalog.Category?>(null) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val entries = remember(imported) { FontCatalog.entries(imported) }
    val visible = remember(entries, category, query, favoritesOnly, favorites) {
        val base = FontCatalog.filter(entries, category, query)
        if (favoritesOnly) base.filter { it.id in favorites } else base
    }
    val recentsEntries = remember(recents, entries) {
        recents.mapNotNull { id -> entries.firstOrNull { it.id == id } }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val result = FontImporter(context).importFromUri(uri, queryDisplayName(context, uri))
            imported = FontTypefaces.importedIds()
            message = when {
                result.ok && result.rejected.isEmpty() ->
                    context.getString(R.string.font_import_ok, result.imported.size)
                result.ok -> context.getString(
                    R.string.font_import_partial, result.imported.size, result.rejected.size,
                )
                else -> context.getString(R.string.font_import_rejected, rejectText(context, result))
            }
        }
    }

    FlameSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                stringResource(R.string.font_picker_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.font_search_hint)) },
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PickerChip(
                    selected = category == null && !favoritesOnly,
                    label = stringResource(R.string.font_cat_all),
                    onClick = { category = null; favoritesOnly = false },
                )
                PickerChip(
                    selected = favoritesOnly,
                    label = stringResource(R.string.font_cat_favorites),
                    onClick = { favoritesOnly = !favoritesOnly },
                )
                FontCatalog.Category.entries.forEach { c ->
                    PickerChip(
                        selected = category == c && !favoritesOnly,
                        label = categoryName(c),
                        onClick = { category = c; favoritesOnly = false },
                    )
                }
            }
            if (recentsEntries.isNotEmpty() && query.isBlank() && !favoritesOnly && category == null) {
                Text(
                    stringResource(R.string.font_recentes),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    recentsEntries.forEach { e ->
                        FontTile(
                            entry = e,
                            selected = e.id == selectedId,
                            favorite = e.id in favorites,
                            imported = FontCatalog.isImported(e.id),
                            compact = true,
                            onPick = {
                                recents = FontCatalog.Recents.touch(recents, it)
                                prefs.saveRecents(recents)
                                onPick(it)
                            },
                            onFavorite = {
                                favorites = FontCatalog.Favorites.toggle(favorites, it)
                                prefs.saveFavorites(favorites)
                            },
                            onDelete = null,
                        )
                    }
                }
            }
            message?.let { msg ->
                Text(
                    msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(380.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(visible, key = { it.id }) { e ->
                    FontTile(
                        entry = e,
                        selected = e.id == selectedId,
                        favorite = e.id in favorites,
                        imported = FontCatalog.isImported(e.id),
                        compact = false,
                        onPick = {
                            recents = FontCatalog.Recents.touch(recents, it)
                            prefs.saveRecents(recents)
                            onPick(it)
                        },
                        onFavorite = {
                            favorites = FontCatalog.Favorites.toggle(favorites, it)
                            prefs.saveFavorites(favorites)
                        },
                        onDelete = if (FontCatalog.isImported(e.id)) ({
                            FontImporter(context).delete(FontCatalog.importedFileName(e.id) ?: "")
                            imported = FontTypefaces.importedIds()
                        }) else null,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    importLauncher.launch(IMPORT_MIME_TYPES)
                }) {
                    Icon(Icons.Filled.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.font_import))
                }
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(R.string.font_import_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private val IMPORT_MIME_TYPES = arrayOf(
    "font/ttf", "font/otf", "application/x-font-ttf", "application/x-font-otf",
    "application/font-sfnt", "application/zip", "application/x-zip-compressed",
    "application/octet-stream",
)

@Composable
private fun categoryName(c: FontCatalog.Category): String = stringResource(
    when (c) {
        FontCatalog.Category.SYSTEM -> R.string.font_cat_system
        FontCatalog.Category.SANS -> R.string.font_cat_sans
        FontCatalog.Category.SERIF -> R.string.font_cat_serif
        FontCatalog.Category.DISPLAY -> R.string.font_cat_display
        FontCatalog.Category.HANDWRITING -> R.string.font_cat_handwriting
        FontCatalog.Category.OTHER -> R.string.font_cat_other
    },
)

private fun rejectText(context: Context, result: FontImportResult): String =
    result.rejected.joinToString(", ") { (name, reason) ->
        name + ": " + context.getString(
            when (reason) {
                FontImportRules.Reject.NOT_A_FONT -> R.string.font_reject_not_font
                FontImportRules.Reject.TOO_BIG -> R.string.font_reject_too_big
                FontImportRules.Reject.ZIP_EMPTY -> R.string.font_reject_zip_empty
                FontImportRules.Reject.ZIP_TOO_MANY -> R.string.font_reject_too_many
                FontImportRules.Reject.BAD_PATH -> R.string.font_reject_bad_path
                FontImportRules.Reject.CORRUPT -> R.string.font_reject_corrupt
            },
        )
    }

/** A category chip — the Flame look (outline, orange when selected). */
@Composable
private fun PickerChip(selected: Boolean, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) PosterOrange else Color.Transparent)
            .border(1.dp, if (selected) PosterOrange else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .clickableNoRipple(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, onClick)
            .padding(horizontal = 12.dp, vertical = 0.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Color(0xFF111010) else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * One tile of the grid: the font's OWN typeface previews it («Aa» + name).
 * Selected = orange frame; the star toggles a favourite; an imported font
 * has a delete button (no function disappears — the file is removed from
 * the app's storage; texts using it fall back to the default and warn).
 */
@Composable
private fun FontTile(
    entry: FontCatalog.Entry,
    selected: Boolean,
    favorite: Boolean,
    imported: Boolean,
    compact: Boolean,
    onPick: (String) -> Unit,
    onFavorite: (String) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val typeface = remember(entry.id) { FontTypefaces.resolve(entry.id, bold = false, italic = false).typeface }
    val family = remember(typeface) { FontFamily(typeface ?: Typeface.DEFAULT) }
    Box(
        modifier = Modifier
            .then(if (compact) Modifier.width(132.dp) else Modifier.fillMaxWidth())
            .height(if (compact) 72.dp else 96.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x33FAF8F5))
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) PosterOrange else MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(12.dp),
            )
            .clickableNoRipple(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { onPick(entry.id) }
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Column(modifier = Modifier.align(Alignment.CenterStart)) {
            Text(
                "Aa",
                fontFamily = family,
                fontSize = if (compact) 22.sp else 28.sp,
                color = PosterPaper,
                maxLines = 1,
            )
            Text(
                entry.displayName,
                fontFamily = family,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Row(modifier = Modifier.align(Alignment.TopEnd)) {
            IconButton(onClick = { onFavorite(entry.id) }, modifier = Modifier.size(32.dp)) {
                Icon(
                    if (favorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                    contentDescription = stringResource(R.string.font_cat_favorites),
                    tint = if (favorite) PosterOrange else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.font_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/** Recents + favourites of the picker, persisted in the app's SharedPreferences. */
internal class FontPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("fonts", Context.MODE_PRIVATE)

    fun recents(): List<String> =
        prefs.getString(KEY_RECENTS, null)?.split('\u0001')?.filter { it.isNotBlank() } ?: emptyList()

    fun saveRecents(list: List<String>) {
        prefs.edit().putString(KEY_RECENTS, list.joinToString("\u0001")).apply()
    }

    fun favorites(): Set<String> = prefs.getStringSet(KEY_FAVORITES, null) ?: emptySet()

    fun saveFavorites(set: Set<String>) {
        prefs.edit().putStringSet(KEY_FAVORITES, set).apply()
    }

    private companion object {
        const val KEY_RECENTS = "recents"
        const val KEY_FAVORITES = "favorites"
    }
}

/** The row that shows the current font (in its own typeface) and opens the picker. */
@Composable
internal fun FontRow(
    selectedId: String,
    missing: Boolean,
    onOpenPicker: () -> Unit,
) {
    val typeface = remember(selectedId) { FontTypefaces.resolve(selectedId, bold = false, italic = false).typeface }
    val family = remember(typeface) { FontFamily(typeface ?: Typeface.DEFAULT) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.text_font),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0x33FAF8F5))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                .clickableNoRipple(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, onOpenPicker)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Aa",
                fontFamily = family,
                fontSize = 24.sp,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                FontCatalog.displayName(selectedId),
                fontFamily = family,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Icon(
                androidx.compose.material.icons.Icons.Filled.ChevronRight,
                contentDescription = stringResource(R.string.font_picker_title),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (missing) {
            // «Fonte em falta usa a predefinida e avisa».
            Text(
                stringResource(R.string.font_missing_warning, FontCatalog.displayName(selectedId)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
