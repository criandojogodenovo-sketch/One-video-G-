package com.onevideog.editor.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.onevideog.editor.R
import com.onevideog.editor.data.OvgProject
import com.onevideog.editor.data.ProjectRepository
import com.onevideog.editor.editor.EditorViewModel
import com.onevideog.editor.editor.ProjectMath
import com.onevideog.editor.ui.common.ConfirmDialog
import com.onevideog.editor.ui.common.TextInputDialog
import com.onevideog.editor.ui.theme.BgDeep
import com.onevideog.editor.ui.theme.BgElevated
import com.onevideog.editor.ui.theme.EdgeLight
import com.onevideog.editor.ui.theme.GlazedOrangeButton
import com.onevideog.editor.ui.theme.GraphiteButton
import com.onevideog.editor.ui.theme.NotoSerifItalicFamily
import com.onevideog.editor.ui.theme.OnOrange
import com.onevideog.editor.ui.theme.OrangeMid
import com.onevideog.editor.ui.theme.PosterButton
import com.onevideog.editor.ui.theme.PosterLine
import com.onevideog.editor.ui.theme.PosterOrange
import com.onevideog.editor.ui.theme.PosterPaperVignette
import com.onevideog.editor.ui.theme.PosterSecondaryButton
import com.onevideog.editor.ui.theme.TextFaint
import com.onevideog.editor.ui.theme.clickableNoRipple
import com.onevideog.editor.ui.theme.litEdge
import com.onevideog.editor.ui.theme.pressScale
import com.onevideog.editor.ui.theme.softGlow
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shell inicial — v0.11.0 (cartaz).
 *
 * Início: cabeçalho com marca + AJUSTES, faixa "EDITOR DE VÍDEO / OFFLINE
 * ✦ 2026", título "Corta. Cria. Evolui." (com "Evolui." em serifa itálica e
 * risco laranja), NOVA COMPOSIÇÃO, PROJETO VAZIO e Recentes por linhas.
 * Saiu: o logo "OG" (ovg_logo), o banner (ovg_home_banner) e a animação do
 * wordmark.
 *
 * Todos os fluxos de projecto (criar/renomear/apagar/abrir) mantêm os
 * exactos caminhos de código e guardas anteriores:
 *  - v0.5.2 anti-duplicação: `creating` no PRIMEIRO gatilho de criação,
 *    nunca rearmado enquanto o ecrã estiver composto;
 *  - v0.5.6: confirmar o diálogo de novo projecto cria o projecto interno
 *    directamente (viewModel.newProject -> onOpenProject -> editor/$id);
 *  - "Projeto vazio" mantido como acção própria no Início.
 */
enum class HomeTab { HOME, PROJECTS, PRESETS, PROFILE }

@Composable
fun ProjectsScreen(
    onOpenProject: (String) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: EditorViewModel,
) {
    val context = LocalContext.current
    val repository = remember { ProjectRepository(context) }
    val scope = rememberCoroutineScope()
    var projects by remember { mutableStateOf<List<OvgProject>>(emptyList()) }
    var selectedTab by remember { mutableStateOf(HomeTab.HOME) }
    var showNewDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<OvgProject?>(null) }
    var deleteTarget by remember { mutableStateOf<OvgProject?>(null) }

    // v0.5.2 anti-duplication guard — see class docs.
    var creating by remember { mutableStateOf(false) }

    suspend fun reload() {
        projects = withContext(Dispatchers.IO) { repository.list() }
    }

    LaunchedEffect(Unit) { reload() }

    val defaultName = stringResource(
        R.string.project_default_name,
        DateFormat.getDateInstance(DateFormat.SHORT).format(Date()),
    )
    val defaultEmptyName = stringResource(R.string.empty_project_name)

    fun createNamed(name: String) {
        if (!creating) {
            creating = true
            viewModel.newProject(name) { id -> onOpenProject(id) }
        }
    }

    // v0.11.0: UMA vinheta suave para todo o shell (radial #FFFFFF 45% →
    // #E9E2DE) — por baixo de todos os separadores.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PosterPaperVignette),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    // Fade + slide curto, 240 ms in / 160 ms out.
                    (fadeIn(tween(240)) + slideInVertically(tween(240)) { it / 20 })
                        .togetherWith(fadeOut(tween(160)))
                },
                label = "homeTabs",
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f),
            ) { tab ->
                when (tab) {
                    HomeTab.HOME -> HomeTabContent(
                        projects = projects,
                        repository = repository,
                        onNewComposition = { if (!creating) showNewDialog = true },
                        onEmptyProject = {
                            if (!creating) {
                                creating = true
                                viewModel.newProject(defaultEmptyName) { id -> onOpenProject(id) }
                            }
                        },
                        onOpenSettings = onOpenSettings,
                        onOpenProjectsTab = { selectedTab = HomeTab.PROJECTS },
                        onOpenProject = onOpenProject,
                    )
                    HomeTab.PROJECTS -> ProjectsTabContent(
                        projects = projects,
                        repository = repository,
                        onOpenProject = onOpenProject,
                        onRename = { renameTarget = it },
                        onDelete = { deleteTarget = it },
                    )
                    HomeTab.PRESETS -> InDevelopmentTabContent(icon = { Icon(Icons.Filled.AutoAwesome, null) })
                    HomeTab.PROFILE -> InDevelopmentTabContent(profile = true)
                }
            }

            OvgBottomBar(
                selected = selectedTab,
                onSelect = { selectedTab = it },
                onNewComposition = { if (!creating) showNewDialog = true },
            )
        }
    }

    if (showNewDialog) {
        TextInputDialog(
            title = stringResource(R.string.new_project),
            initial = defaultName,
            hint = stringResource(R.string.project_name_hint),
            confirmLabel = stringResource(R.string.new_project),
            onConfirm = { name ->
                showNewDialog = false
                createNamed(name)
            },
            onDismiss = { showNewDialog = false },
        )
    }

    renameTarget?.let { target ->
        TextInputDialog(
            title = stringResource(R.string.rename_project),
            initial = target.name,
            hint = stringResource(R.string.project_name_hint),
            confirmLabel = stringResource(R.string.save),
            onConfirm = { name ->
                renameTarget = null
                scope.launch {
                    withContext(Dispatchers.IO) { repository.rename(target.id, name) }
                    reload()
                }
            },
            onDismiss = { renameTarget = null },
        )
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = stringResource(R.string.delete_project_confirm_title),
            body = stringResource(R.string.delete_project_confirm_body, target.name),
            confirmLabel = stringResource(R.string.delete),
            onConfirm = {
                deleteTarget = null
                scope.launch {
                    withContext(Dispatchers.IO) { repository.delete(target.id) }
                    reload()
                }
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

// ------------------------------------------------------------------ Início

@Composable
private fun HomeTabContent(
    projects: List<OvgProject>,
    repository: ProjectRepository,
    onNewComposition: () -> Unit,
    onEmptyProject: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProjectsTab: () -> Unit,
    onOpenProject: (String) -> Unit,
) {
    // Sem contentPadding horizontal: a faixa e as linhas das listas vão de
    // borda a borda; os restantes itens pagam as margens próprias.
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
    ) {
        item(key = "header") { HomeHeader(onOpenSettings = onOpenSettings) }
        item(key = "strip") { HomeStrip() }
        item(key = "title") { HomeTitle() }
        item(key = "newComposition") {
            PosterButton(
                onClick = onNewComposition,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 25.dp, top = 26.dp)
                    .height(58.dp),
            ) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(R.string.new_composition),
                    style = MaterialTheme.typography.labelLarge,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
        item(key = "emptyProject") {
            PosterSecondaryButton(
                onClick = onEmptyProject,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 22.dp, top = 14.dp)
                    .height(52.dp),
            ) {
                Icon(
                    Icons.Filled.VideocamOff,
                    contentDescription = stringResource(R.string.a11y_empty_project),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(R.string.empty_project),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        item(key = "recentesHeader") {
            RecentesHeader(
                count = projects.size,
                onOpen = onOpenProjectsTab,
            )
        }
        if (projects.isEmpty()) {
            item(key = "recentesEmpty") {
                Text(
                    stringResource(R.string.projects_empty_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        } else {
            recentProjectItems(
                projects = projects.take(4),
                repository = repository,
                onOpenProject = onOpenProject,
            )
        }
    }
}

/**
 * Cabeçalho do Início: marca à esquerda (bloco laranja + FLAME EDITOR em
 * Inter Tight 800), AJUSTES à direita. Sem avatar, sem imagem de logótipo.
 */
@Composable
private fun HomeHeader(onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Marca: quadrado laranja + nome — sem imagem de logótipo (o "OG"
        // e o banner antigos saíram).
        Box(modifier = Modifier.size(16.dp).background(PosterOrange))
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(R.string.home_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.weight(1f))
        PosterSecondaryButton(
            onClick = onOpenSettings,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = 12.dp, vertical = 8.dp,
            ),
            shadowOffset = 0.dp,
        ) {
            Icon(
                Icons.Filled.Settings,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                stringResource(R.string.settings),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/**
 * Faixa do cartaz: "EDITOR DE VÍDEO / OFFLINE ✦ 2026" entre duas linhas —
 * mono, maiúsculas, de borda a borda.
 */
@Composable
private fun HomeStrip() {
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.onSurface)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(R.string.home_strip),
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 2.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Título do cartaz: "Corta. Cria." em Inter Tight 800 e "Evolui." em Noto
 * Serif Italic com risco laranja por baixo (desenhado atrás do texto).
 */
@Composable
private fun HomeTitle() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 26.dp),
    ) {
        Text(
            stringResource(R.string.home_title_line1),
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Box {
            // Risco laranja — atrás do texto, pela zona inferior da palavra.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawBehind {
                        drawRect(
                            color = PosterOrange,
                            topLeft = Offset(0f, size.height * 0.72f),
                            size = Size(size.width, size.height * 0.17f),
                        )
                    },
            )
            Text(
                stringResource(R.string.home_title_line2),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontFamily = NotoSerifItalicFamily,
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Cabeçalho de secção "RECENTES" + VER TODOS. */
@Composable
private fun RecentesHeader(count: Int, onOpen: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 30.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.home_recent).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            letterSpacing = 1.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        // Toque mínimo 48dp: área de toque generosa, texto mono.
        Text(
            stringResource(R.string.see_all_projects).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            letterSpacing = 1.5.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .clickable(onClick = onOpen)
                .padding(horizontal = 10.dp, vertical = 12.dp),
        )
    }
    if (count > 0) {
        HorizontalDivider(thickness = 1.dp, color = PosterLine)
    }
}

// ------------------------------------------------------------------ Projetos

@Composable
private fun ProjectsTabContent(
    projects: List<OvgProject>,
    repository: ProjectRepository,
    onOpenProject: (String) -> Unit,
    onRename: (OvgProject) -> Unit,
    onDelete: (OvgProject) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 18.dp, end = 18.dp, top = 14.dp, bottom = 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "projectsTitle") {
            Text(
                stringResource(R.string.tab_projects),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
            )
        }
        if (projects.isEmpty()) {
            item(key = "empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        Icons.Filled.Videocam,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(56.dp),
                    )
                    Text(
                        stringResource(R.string.projects_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                    Text(
                        stringResource(R.string.projects_empty_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        } else {
            items(projects, key = { it.id }) { project ->
                ProjectCard(
                    project = project,
                    repository = repository,
                    onOpen = { onOpenProject(project.id) },
                    onRename = { onRename(project) },
                    onDelete = { onDelete(project) },
                    showMenu = true,
                )
            }
        }
    }
}

/** Lista de recentes do Início — linhas separadas, sem cartões. */
private fun LazyListScope.recentProjectItems(
    projects: List<OvgProject>,
    repository: ProjectRepository,
    onOpenProject: (String) -> Unit,
) {
    items(projects, key = { "recent_" + it.id }) { project ->
        ProjectRow(
            project = project,
            repository = repository,
            onOpen = { onOpenProject(project.id) },
            showMenu = false,
        )
        HorizontalDivider(thickness = 1.dp, color = PosterLine)
    }
}

/**
 * v0.11.0: linha de projecto do cartaz — sem cartão, sem cantos: conteúdo +
 * hairline por baixo. Toque mínimo 64dp de altura.
 */
@Composable
private fun ProjectRow(
    project: OvgProject,
    repository: ProjectRepository,
    onOpen: () -> Unit,
    showMenu: Boolean,
    onRename: () -> Unit = {},
    onDelete: () -> Unit = {},
) {
    var menuOpen by remember { mutableStateOf(false) }
    val thumbFile = remember(project.id, project.updatedAtEpochMs) {
        repository.homeThumbnailFile(project.id)
    }
    val dateText = remember(project.updatedAtEpochMs) {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            .format(Date(project.updatedAtEpochMs))
    }
    val interaction = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickableNoRipple(interaction, onOpen)
            .padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = 56.dp, height = 40.dp)
                .border(1.dp, PosterLine),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbFile != null && thumbFile.exists()) {
                Thumbnail(file = thumbFile)
            } else {
                Icon(
                    Icons.Filled.Videocam,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                project.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                stringResource(
                    R.string.clips_and_duration,
                    project.clips.size,
                    formatDuration(ProjectMath.projectDurationMs(project)),
                ) + " · " + dateText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (showMenu) {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.rename_project)) },
                        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.delete)) },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
            }
        } else {
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Cartão antigo do separador Projetos (migrado para linha no commit seguinte). */
@Composable
private fun ProjectCard(
    project: OvgProject,
    repository: ProjectRepository,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    showMenu: Boolean,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val thumbFile = remember(project.id, project.updatedAtEpochMs) {
        repository.homeThumbnailFile(project.id)
    }
    val dateText = remember(project.updatedAtEpochMs) {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            .format(Date(project.updatedAtEpochMs))
    }
    val shape = RoundedCornerShape(18.dp)
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction, pressedScale = 0.98f)
            .softGlow(6.dp, shape, androidx.compose.ui.graphics.Color.Black)
            .clip(shape)
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0.0f to MaterialTheme.colorScheme.surfaceVariant,
                    1.0f to MaterialTheme.colorScheme.surface,
                ),
            )
            .litEdge(shape)
            .clickableNoRipple(interaction, onOpen),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 92.dp, height = 62.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceDim),
                contentAlignment = Alignment.Center,
            ) {
                if (thumbFile != null && thumbFile.exists()) {
                    Thumbnail(file = thumbFile)
                } else {
                    Icon(
                        Icons.Filled.Videocam,
                        contentDescription = null,
                        tint = EdgeLight,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    project.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                )
                Text(
                    stringResource(
                        R.string.clips_and_duration,
                        project.clips.size,
                        formatDuration(ProjectMath.projectDurationMs(project)),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = OrangeMid,
                )
                Text(
                    dateText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (showMenu) {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.rename_project)) },
                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onRename()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete)) },
                            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            },
                        )
                    }
                }
            } else {
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = TextFaint,
                )
            }
        }
    }
}

/** Decode assíncrono da miniatura (mesmo comportamento da lista anterior). */
@Composable
private fun Thumbnail(file: File) {
    var imageBitmap by remember(file.absolutePath) {
        mutableStateOf<ImageBitmap?>(null)
    }
    LaunchedEffect(file.absolutePath) {
        imageBitmap = withContext(Dispatchers.IO) {
            android.graphics.BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
        }
    }
    imageBitmap?.let { bmp ->
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

// ------------------------------------------------------------------ placebos

/** Presets / Perfil — ecrãs placeholder honestos (removidos no commit seguinte). */
@Composable
private fun InDevelopmentTabContent(
    icon: (@Composable () -> Unit)? = null,
    profile: Boolean = false,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (profile) {
                Icon(
                    Icons.Filled.Person,
                    contentDescription = null,
                    tint = OrangeMid,
                    modifier = Modifier.size(34.dp),
                )
            } else {
                icon?.invoke()
            }
        }
        Text(
            stringResource(R.string.in_development),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(top = 20.dp),
        )
        Text(
            stringResource(R.string.in_development_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

// ------------------------------------------------------------------ bottom bar

/** Barra inferior: Início | Projetos | (+) | Presets | Perfil (v0.9.2, transitória). */
@Composable
private fun OvgBottomBar(
    selected: HomeTab,
    onSelect: (HomeTab) -> Unit,
    onNewComposition: () -> Unit,
) {
    val barShape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(84.dp),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                .fillMaxWidth()
                .height(60.dp)
                .softGlow(10.dp, barShape, androidx.compose.ui.graphics.Color.Black)
                .clip(barShape)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        0.0f to MaterialTheme.colorScheme.surfaceVariant,
                        1.0f to MaterialTheme.colorScheme.surface,
                    ),
                )
                .litEdge(barShape, topAlpha = 0.26f, bottomAlpha = 0.05f),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BottomItem(
                    icon = Icons.Filled.Home,
                    label = stringResource(R.string.tab_home),
                    a11y = stringResource(R.string.a11y_tab_home),
                    selected = selected == HomeTab.HOME,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelect(HomeTab.HOME) },
                )
                BottomItem(
                    icon = Icons.Filled.VideoLibrary,
                    label = stringResource(R.string.tab_projects),
                    a11y = stringResource(R.string.a11y_tab_projects),
                    selected = selected == HomeTab.PROJECTS,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelect(HomeTab.PROJECTS) },
                )
                Spacer(Modifier.width(56.dp))
                BottomItem(
                    icon = Icons.Filled.AutoAwesome,
                    label = stringResource(R.string.tab_presets),
                    a11y = stringResource(R.string.a11y_tab_presets),
                    selected = selected == HomeTab.PRESETS,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelect(HomeTab.PRESETS) },
                )
                BottomItem(
                    icon = Icons.Filled.Person,
                    label = stringResource(R.string.tab_profile),
                    a11y = stringResource(R.string.a11y_tab_profile),
                    selected = selected == HomeTab.PROFILE,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelect(HomeTab.PROFILE) },
                )
            }
        }
        // Central (+) — cria composição (mesma guarda anti-duplicação).
        GlazedOrangeButton(
            onClick = onNewComposition,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = 2.dp)
                .size(52.dp),
            shape = CircleShape,
            elevation = 10.dp,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        ) {
            Icon(
                Icons.Filled.Add,
                contentDescription = stringResource(R.string.a11y_tab_new),
                tint = OnOrange,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@Composable
private fun BottomItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    a11y: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier
            .clickableNoRipple(remember { MutableInteractionSource() }, onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            icon,
            contentDescription = a11y,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

internal fun formatDuration(ms: Long): String {
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
