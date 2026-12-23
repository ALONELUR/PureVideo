package dev.njzy.purevideo.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.hover.SpatialHoverEffectGroup
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.hover.spatialHoverEffectGroup
import com.pico.spatial.ui.foundation.hover.tween
import dev.njzy.purevideo.core.model.*
import dev.njzy.purevideo.core.offline.OfflineStatus
import dev.njzy.purevideo.core.source.*
import kotlinx.coroutines.*

@Composable
fun Field(
    label: String,
    value: String,
    secret: Boolean = false,
    imeAction: ImeAction = ImeAction.Default,
    onImeAction: (() -> Unit)? = null,
    autoFocus: Boolean = false,
    change: (String) -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val group = remember { SpatialHoverEffectGroup.obtain() }
    val focusToken = remember { Any() }
    val focusRequester = remember { FocusRequester() }
    DisposableEffect(focusToken) {
        onDispose { KeyboardShortcutRegistry.setTextInputFocused(focusToken, false) }
    }
    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            delay(60L)
            runCatching { focusRequester.requestFocus() }
        }
    }
    Box(
        Modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .spatialHoverEffectGroup(group),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier.matchParentSize()
                .clip(shape)
                .background(Color.White.copy(alpha = 0.06f))
                .border(0.75.dp, Color.White.copy(alpha = 0.12f), shape)
        )
        Box(
            Modifier.matchParentSize()
                .spatialHoverEffect {
                    animation(tween(durationMillis = 140, easing = FastOutSlowInEasing)) {
                        alpha(if (it.isActive) 1f else 0f)
                    }
                }
                .clip(shape)
                .background(Color.White.copy(alpha = 0.06f))
                .border(1.dp, Color.White.copy(alpha = 0.28f), shape)
        )
        BasicTextField(
            value = value,
            onValueChange = change,
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .focusRequester(focusRequester)
                    .onFocusChanged { focusState ->
                        KeyboardShortcutRegistry.setTextInputFocused(
                            focusToken,
                            focusState.isFocused,
                        )
                    },
            singleLine = true,
            textStyle = TextStyle(color = PVColors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium),
            cursorBrush = SolidColor(PVColors.accent),
            keyboardOptions = KeyboardOptions(imeAction = imeAction),
            keyboardActions =
                KeyboardActions(
                    onSearch = { onImeAction?.invoke() },
                    onGo = { onImeAction?.invoke() },
                    onDone = { onImeAction?.invoke() },
                ),
            visualTransformation =
                if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            decorationBox = { inner ->
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) {
                        PVText(
                            label,
                            style = PicoTheme.typography.bodyLarge.copy(fontSize = 14.5.sp),
                            color = PVColors.textTertiary,
                        )
                    }
                    inner()
                }
            },
        )
    }
}

/**
 * Unified Dark Obsidian Sheet Row:
 * Zero nested grey boxes — frameless clean rows separated by 0.5dp hairlines,
 * restrained Color.White.copy(0.12f) selected tint, and hover-only soft highlight.
 */
@Composable
private fun SheetRowItem(
    title: String,
    subtitle: String? = null,
    icon: ImageVector,
    selected: Boolean = false,
    showTopDivider: Boolean = false,
    onClick: () -> Unit,
) {
    val rowShape = RoundedCornerShape(12.dp)
    val group = remember { SpatialHoverEffectGroup.obtain() }
    Column(Modifier.fillMaxWidth()) {
        if (showTopDivider) {
            HairlineHorizontalDivider(Modifier.padding(horizontal = 10.dp, vertical = 2.dp))
        }
        Box(
            Modifier.fillMaxWidth()
                .spatialHoverEffectGroup(group)
                .silentClick(title, onClick)
        ) {
            if (selected) {
                Box(
                    Modifier.matchParentSize()
                        .clip(rowShape)
                        .background(Color.White.copy(alpha = 0.12f))
                )
            } else {
                Box(
                    Modifier.matchParentSize()
                        .spatialHoverEffect {
                            animation(tween(durationMillis = 140, easing = FastOutSlowInEasing)) {
                                alpha(if (it.isActive) 1f else 0f)
                            }
                        }
                        .clip(rowShape)
                        .background(Color.White.copy(alpha = 0.09f))
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                Box(
                    Modifier.size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.06f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Glyph(
                        icon,
                        color = if (selected) Color.White else PVColors.textSecondary,
                        size = 18.dp,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    PVText(
                        title,
                        style =
                            PicoTheme.typography.titleSmall.copy(
                                fontSize = 15.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                        color = if (selected) Color.White else PVColors.textPrimary.copy(alpha = 0.92f),
                        maxLines = 2,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        PVText(
                            subtitle,
                            style = PicoTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                            color = Color.White.copy(alpha = 0.62f),
                            maxLines = 2,
                        )
                    }
                }
                if (selected) {
                    Glyph(icons.Check, color = Color.White, size = 18.dp)
                } else {
                    Glyph(icons.KeyboardArrowRight, color = PVColors.textMuted, size = 18.dp)
                }
            }
        }
    }
}

@Composable
fun Qr(l: Library) {
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var status by remember { mutableStateOf("正在申请二维码…") }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        try {
            val j = withContext(Dispatchers.IO) { qr() }
            val bits =
                MultiFormatWriter().encode(j.getString("url"), BarcodeFormat.QR_CODE, 320, 320)
            image =
                Bitmap.createBitmap(
                        IntArray(320 * 320) {
                            if (bits[it % 320, it / 320]) android.graphics.Color.BLACK
                            else android.graphics.Color.WHITE
                        },
                        320,
                        320,
                        Bitmap.Config.ARGB_8888,
                    )
                    .asImageBitmap()
            status = "请使用哔哩哔哩 App 扫码登录"
            repeat(70) {
                delay(2500)
                val (code, source) = withContext(Dispatchers.IO) { poll(j.getString("qrcode_key")) }
                if (source != null) {
                    l.add(source)
                    return@LaunchedEffect
                }
                if (code == 86090) status = "已扫描，请在手机上确认登录"
                if (code == 86038) {
                    status = "二维码已失效，请刷新"
                    image = null
                    return@LaunchedEffect
                }
            }
            status = "二维码已过期"
            image = null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            status = "登录申请失败，请重试"
            image = null
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        image?.let {
            Box(
                Modifier.clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFFF6F7FA))
                    .padding(12.dp)
            ) {
                Image(it, "登录二维码", Modifier.size(236.dp))
            }
        }
        PVText(
            status,
            style = PicoTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
            color = PVColors.textSecondary,
        )
        Pill("刷新二维码", icons.Refresh, compact = true) {
            image = null
            attempt++
        }
    }
}

@Composable
fun Dialogs(l: Library, local: () -> Unit) {
    val what = l.sheet
    val clip = LocalClipboardManager.current
    val offlineTasks by l.offline.tasks.collectAsState()
    val completedOfflineCount =
        remember(offlineTasks) { offlineTasks.count { it.status == OfflineStatus.COMPLETED } }
    val activeOfflineCount =
        remember(offlineTasks) {
            offlineTasks.count {
                it.status == OfflineStatus.DOWNLOADING || it.status == OfflineStatus.QUEUED
            }
        }
    ObsidianSheet(
        title = what.ifBlank { "无法加载" },
        onDismissRequest = { l.cancel() },
        width = 468.dp,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (l.error != "") {
                if (what.isBlank()) {
                    // Single-layer clean spatial error card — zero nested inner grey box
                    Column(
                        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        PVText(
                            l.error,
                            style =
                                PicoTheme.typography.bodyLarge.copy(
                                    fontSize = 15.sp,
                                    lineHeight = 22.sp,
                                    fontWeight = FontWeight.Normal,
                                ),
                            color = PVColors.textSecondary,
                            maxLines = 4,
                        )
                        if (l.s.kind != Kind.OFFLINE && completedOfflineCount > 0) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                Pill(
                                    "前往离线缓存（已缓存 $completedOfflineCount 部）",
                                    PVIcons.BrandOffline,
                                    white = true,
                                    compact = true,
                                ) {
                                    l.openOfflineDownloads()
                                }
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Pill("切换来源", icons.List) { l.modal("切换来源") }
                            l.retry?.let {
                                Pill(
                                    "重试",
                                    icons.Refresh,
                                    white = !(l.s.kind != Kind.OFFLINE && completedOfflineCount > 0),
                                    go = it,
                                )
                            }
                        }
                    }
                } else {
                    // Inline form error banner — clean frameless row without double-bordered inner box
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Glyph(icons.Info, color = PVColors.gold, size = 18.dp)
                        PVText(
                            l.error,
                            style =
                                PicoTheme.typography.bodyMediumMultiline.copy(
                                    fontSize = 13.5.sp,
                                    lineHeight = 19.sp,
                                ),
                            color = PVColors.gold.copy(alpha = 0.94f),
                            maxLines = 3,
                        )
                    }
                }
            }

            key(what) {
                var name by remember { mutableStateOf("") }
                var input by remember { mutableStateOf("") }
                var user by remember { mutableStateOf("") }
                var pw by remember { mutableStateOf("") }
                var token by remember { mutableStateOf("") }
                var root by remember { mutableStateOf("") }

                when (what) {
                    "切换来源" -> {
                        Column(Modifier.fillMaxWidth()) {
                            l.sources.forEachIndexed { idx, s ->
                                val icon =
                                    when (s.kind) {
                                        Kind.BILI -> PVIcons.BrandBilibili
                                        Kind.OFFLINE -> PVIcons.BrandOffline
                                        Kind.EMBY -> PVIcons.BrandEmby
                                        Kind.JELLYFIN -> PVIcons.BrandJellyfin
                                        Kind.DAV -> PVIcons.BrandWebDav
                                        Kind.SMB -> PVIcons.SmbServer
                                        else -> icons.Folder
                                    }
                                val rowTitle =
                                    if (s.kind == Kind.BILI) "B 站" else s.name
                                val sub =
                                    when (s.kind) {
                                        Kind.BILI ->
                                            if (s.id == "public") "游客推荐"
                                            else {
                                                val uname = s.name.removePrefix("B 站 · ").trim()
                                                if (uname.isNotBlank() && uname != "B 站") "已登录 · $uname"
                                                else "已登录账号"
                                            }
                                        Kind.OFFLINE ->
                                            when {
                                                activeOfflineCount > 0 && completedOfflineCount > 0 ->
                                                    "已缓存 $completedOfflineCount 部 · $activeOfflineCount 项下载中"
                                                activeOfflineCount > 0 -> "$activeOfflineCount 项下载任务进行中"
                                                completedOfflineCount > 0 -> "已缓存 $completedOfflineCount 部 · 无网即播"
                                                else -> "无网零流量观看本机已缓存影片"
                                            }
                                        Kind.EMBY -> "Emby · ${s.root}"
                                        Kind.JELLYFIN -> "Jellyfin · ${s.root}"
                                        Kind.DAV -> s.root
                                        Kind.SMB -> "SMB · ${s.root}"
                                        else -> "本机授权目录"
                                    }
                                SheetRowItem(
                                    title = rowTitle,
                                    subtitle = sub,
                                    icon = icon,
                                    selected = s == l.s,
                                    showTopDivider = idx > 0,
                                ) {
                                    l.choose(s)
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        HairlineHorizontalDivider()
                        Spacer(Modifier.height(2.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Pill("添加新来源", icons.Add, compact = true) {
                                l.modal("添加来源")
                            }
                        }
                    }

                    "添加来源" -> {
                        Column(Modifier.fillMaxWidth()) {
                            SheetRowItem("连接 Emby 媒体库", "支持海报墙、继续观看与多版本", PVIcons.BrandEmby) {
                                l.modal("Emby")
                            }
                            SheetRowItem("连接 Jellyfin 媒体库", "支持海报墙、继续观看、HDR 与 3D 原盘", PVIcons.BrandJellyfin, showTopDivider = true) {
                                l.modal("Jellyfin")
                            }
                            SheetRowItem("连接 SMB 局域网共享", "直连 NAS 共享目录，支持 3D 蓝光原盘与外挂字幕", PVIcons.SmbServer, showTopDivider = true) {
                                l.modal("SMB")
                            }
                            SheetRowItem("添加 WebDAV 网盘", "支持目录浏览、Range 播放与同目录字幕", PVIcons.BrandWebDav, showTopDivider = true) {
                                l.modal("WebDAV")
                            }
                            SheetRowItem("授权本机目录", "通过系统文件选择器读取本机视频与 ISO", icons.Folder, showTopDivider = true, onClick = local)
                            SheetRowItem("哔哩哔哩扫码登录", "同步账号画质权限与弹幕体验", PVIcons.BrandBilibili, showTopDivider = true) {
                                l.modal("扫码登录")
                            }
                        }
                    }

                    "扫码登录" -> Qr(l)

                    "设置" -> {
                        val ctx = LocalContext.current
                        val versionName =
                            remember(ctx) {
                                runCatching {
                                        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
                                    }
                                    .getOrNull()
                                    ?.takeIf { it.isNotBlank() }
                                    ?: "1.0.40"
                            }
                        // Quick Tools (frameless hairline rows)
                        ObsidianSectionHeader("快捷工具")
                        Column(Modifier.fillMaxWidth()) {
                            SheetRowItem("刷新当前页面", "重新获取当前视图最新内容", icons.Refresh) {
                                l.cancel()
                                l.refresh()
                            }
                            SheetRowItem("打开本机目录", "浏览本机视频与蓝光原盘 ISO", icons.Folder, showTopDivider = true, onClick = local)
                            SheetRowItem("打开网络链接", "输入 HTTP(S) 直链、原盘 ISO 或 B 站 BV 号", icons.Link, showTopDivider = true) {
                                l.modal("打开链接")
                            }
                            if (l.s.kind == Kind.BILI && l.s.id == "public") {
                                SheetRowItem("哔哩哔哩扫码登录", "同步账号画质权限与弹幕体验", icons.QrCode, showTopDivider = true) {
                                    l.modal("扫码登录")
                                }
                            }
                            SheetRowItem("观看历史", "查看并续播当前来源的播放记录", icons.PlayCircle, showTopDivider = true) {
                                l.modal("观看历史")
                            }
                            SheetRowItem("添加来源", "连接 Emby、Jellyfin、SMB、WebDAV 或本机目录", icons.Add, showTopDivider = true) {
                                l.modal("添加来源")
                            }
                            if (l.s != l.guest && l.s != l.offlineSource) {
                                SheetRowItem("移除当前来源", "移除 ${l.s.name} 及其加密凭据", icons.Delete, showTopDivider = true) {
                                    l.modal("移除来源")
                                }
                            }
                        }

                        Spacer(Modifier.height(2.dp))
                        HairlineHorizontalDivider()
                        ObsidianSectionHeader("播放体验")
                        SettingToggleRow(
                            title = "摘下头显自动暂停",
                            subtitle = "仅在取下头显或息屏时自动暂停，透视打开其他应用不中断",
                            checked = l.autoPauseOnDoff,
                        ) { enabled ->
                            l.updateAutoPauseOnDoff(enabled)
                        }

                        Spacer(Modifier.height(2.dp))
                        HairlineHorizontalDivider()
                        ObsidianSectionHeader("主窗口尺寸预设（自由拖拽自动记忆）")
                        val presets = listOf(1120, 1280, 1536)
                        val savedW = l.browseWidthDp
                        val savedH = l.browseHeightDp
                        val matchedBrowseIdx =
                            presets.indexOfFirst { kotlin.math.abs(it - savedW) <= 16 }
                        ObsidianSegmentedControl(
                            options = listOf("紧凑 1120", "标准 1280", "宽幅 1536"),
                            selectedIndex = matchedBrowseIdx,
                            onSelect = { idx ->
                                l.setBrowseWindowPreset(presets[idx])
                                l.cancel()
                            },
                        )
                        PVText(
                            if (matchedBrowseIdx >= 0) "当前 ${savedW}×${savedH} dp · 重启与退出播放自动恢复"
                            else "已记忆自定义主窗口 ${savedW}×${savedH} dp · 重启自动恢复",
                            style = PicoTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                            color = PVColors.textTertiary,
                            maxLines = 1,
                        )

                        Spacer(Modifier.height(2.dp))
                        Row(
                            Modifier.fillMaxWidth().padding(top = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PVText(
                                "PureVideo · PICO OS 6 空间影院",
                                style = PicoTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                color = PVColors.textTertiary,
                            )
                            PVText(
                                "v$versionName",
                                style =
                                    PicoTheme.typography.labelMedium.copy(
                                        fontSize = 12.sp,
                                        fontFeatureSettings = "tnum",
                                    ),
                                color = PVColors.textMuted,
                            )
                        }
                    }

                    "观看历史" -> {
                        val rows = remember(l.s) { l.vault.history(l.s) }
                        if (rows.isEmpty()) {
                            PVText(
                                "此来源暂无观看历史",
                                style = PicoTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                                color = PVColors.textSecondary,
                                modifier = Modifier.padding(vertical = 18.dp),
                            )
                        } else {
                            Column(Modifier.fillMaxWidth()) {
                                rows.forEachIndexed { idx, h ->
                                    SheetRowItem(
                                        title = h.name,
                                        subtitle =
                                            (if (h.title.isBlank()) "" else "标题 ${h.title} · ") +
                                                "上次看到 " + clock(h.pos),
                                        icon = icons.PlayCircle,
                                        showTopDivider = idx > 0,
                                    ) {
                                        l.cancel()
                                        l.playHistory(h)
                                    }
                                }
                            }
                        }
                    }

                    "移除来源" -> {
                        PVText(
                            "移除后将清除 ${l.s.name} 的连接配置与本地播放历史索引。",
                            style = PicoTheme.typography.bodyMediumMultiline.copy(fontSize = 14.sp),
                            color = PVColors.textSecondary,
                            maxLines = 3,
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                        ) {
                            Pill("取消", compact = true) { l.cancel() }
                            Pill("确认移除", icons.Delete, white = true, compact = true) { l.remove() }
                        }
                    }

                    "原盘标题" ->
                        l.pending?.let { t ->
                            Column(Modifier.fillMaxWidth()) {
                                t.titles.forEachIndexed { idx, title ->
                                    SheetRowItem(
                                        title =
                                            (if (title.main) "正片 " else "标题 ") +
                                                title.id +
                                                "  ·  " +
                                                clock(title.duration) +
                                                "  ·  ${title.chapters.size} 章",
                                        subtitle =
                                            buildString {
                                                append(title.tracks)
                                                if (title.stereo) {
                                                    if (isNotEmpty()) append(" · ")
                                                    val layoutTag =
                                                        title.mvcLayout.ifBlank {
                                                            if (title.ssif) "SSIF" else "Dual-M2TS"
                                                        }
                                                    append("BD 3D MVC ($layoutTag) · 真双眼全宽 SBS")
                                                }
                                            },
                                        icon = icons.Movie,
                                        selected = title.main,
                                        showTopDivider = idx > 0,
                                    ) {
                                        l.select(t, title)
                                    }
                                }
                            }
                        }

                    "SMB" -> {
                        Field("显示名称（可选）", name) { name = it }
                        Field("服务器地址（IP 或主机名，如 192.168.1.10）", input) { input = it }
                        Field("共享名称（如 Media）", token) { token = it }
                        Field("子目录路径（可选）", root) { root = it }
                        Field("用户名（留空访客，支持 域\\用户）", user) { user = it }
                        Field("密码", pw, true) { pw = it }
                        if (!l.busy) {
                            Spacer(Modifier.height(2.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                Pill("测试并保存", icons.Check, white = true) {
                                    l.task({
                                        connectSmb(name, input, token, root, user, pw)
                                    }) {
                                        l.add(it)
                                    }
                                }
                            }
                        }
                    }

                    "Emby",
                    "Jellyfin",
                    "WebDAV" -> {
                        val isMediaForm = what == "Emby" || what == "Jellyfin"
                        Field("显示名称", name) { name = it }
                        Field("服务器地址（含 http:// 或 https://）", input) { input = it }
                        if (what == "WebDAV") Field("根目录路径（可选）", root) { root = it }
                        Field("用户名", user) { user = it }
                        Field("密码", pw, true) { pw = it }
                        if (isMediaForm) Field("或直接填写 API Key", token, true) { token = it }
                        if (input.startsWith("http:")) {
                            PVText(
                                "提示：HTTP 会明文传输，请仅在可信局域网使用",
                                style = PicoTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                color = PVColors.gold,
                            )
                        }
                        if (!l.busy) {
                            Spacer(Modifier.height(2.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                Pill("测试并保存", icons.Check, white = true) {
                                    l.task({
                                        val title = name.ifBlank { what }
                                        when (what) {
                                            "Emby" ->
                                                connectEmby(title, input.trim(), user, pw, token).also {
                                                    Emby(it).page("home", 1)
                                                }
                                            "Jellyfin" ->
                                                connectJellyfin(title, input.trim(), user, pw, token).also {
                                                    Emby(it).page("home", 1)
                                                }
                                            else -> {
                                                val u =
                                                    safe(input.trim().trimEnd('/') + "/" + root.trim('/'))
                                                        .newBuilder()
                                                        .apply { if (root.isNotBlank()) addPathSegment("") }
                                                        .build()
                                                require(u.query == null)
                                                SourceInstance(
                                                        Kind.DAV,
                                                        title,
                                                        u.toString(),
                                                        user,
                                                        pw,
                                                        digest(user),
                                                    )
                                                    .also { dav(it, it.root) }
                                            }
                                        }
                                    }) {
                                        l.add(it)
                                    }
                                }
                            }
                        }
                    }

                    "搜索",
                    "打开链接" -> {
                        val isSearch = what == "搜索"
                        fun submitNow(raw: String) {
                            val trimmed = raw.trim()
                            if (trimmed.isBlank() || l.busy) return
                            if (isSearch) {
                                l.recordSearchQuery(trimmed)
                                l.visit(NavigationNode("q:$trimmed", trimmed))
                            } else {
                                l.link(trimmed)
                            }
                        }
                        Field(
                            label = if (isSearch) "输入片名、关键词…" else "输入 HTTP(S) 直链或 B 站 BV 号",
                            value = input,
                            secret = false,
                            imeAction = if (isSearch) ImeAction.Search else ImeAction.Go,
                            onImeAction = { submitNow(input) },
                            autoFocus = true,
                        ) {
                            input = it
                        }
                        if (isSearch && l.searchHistory.isNotEmpty()) {
                            Column(
                                Modifier.fillMaxWidth().padding(top = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    ObsidianSectionHeader("最近搜索")
                                    PVText(
                                        "清空",
                                        modifier =
                                            Modifier.clip(CircleShape)
                                                .silentClick("清空最近搜索") { l.clearSearchHistory() }
                                                .padding(horizontal = 8.dp, vertical = 2.dp),
                                        style = PicoTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                                        color = PVColors.textTertiary,
                                    )
                                }
                                Row(
                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    l.searchHistory.forEach { term ->
                                        val chipGroup = remember { SpatialHoverEffectGroup.obtain() }
                                        Box(
                                            Modifier.height(32.dp)
                                                .spatialHoverEffectGroup(chipGroup)
                                                .silentClick("搜索 $term") {
                                                    input = term
                                                    submitNow(term)
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Box(
                                                Modifier.matchParentSize()
                                                    .clip(CircleShape)
                                                    .background(Color.White.copy(alpha = 0.08f))
                                                    .border(0.6.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                                            )
                                            Box(
                                                Modifier.matchParentSize()
                                                    .spatialHoverEffect {
                                                        animation(tween(durationMillis = 135, easing = FastOutSlowInEasing)) {
                                                            alpha(if (it.isActive) 1f else 0f)
                                                        }
                                                    }
                                                    .clip(CircleShape)
                                                    .background(Color.White.copy(alpha = 0.14f))
                                            )
                                            PVText(
                                                term,
                                                modifier = Modifier.padding(horizontal = 12.dp),
                                                style = PicoTheme.typography.labelMedium.copy(fontSize = 12.5.sp),
                                                color = PVColors.textPrimary.copy(alpha = 0.90f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                        ) {
                            Pill("粘贴剪贴板", icons.Edit, compact = true) {
                                input = clip.getText()?.text.orEmpty()
                            }
                            if (input.isNotBlank() && !l.busy) {
                                Pill(
                                    what,
                                    if (isSearch) icons.Search else icons.PlayArrow,
                                    white = true,
                                    compact = true,
                                ) {
                                    submitNow(input)
                                }
                            }
                        }
                    }
                }
            }

            if (l.busy) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CometSpinner(size = 16.dp)
                    PVText(
                        "正在连接…",
                        style = PicoTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Medium),
                        color = PVColors.textSecondary,
                    )
                }
            }
        }
    }
}
