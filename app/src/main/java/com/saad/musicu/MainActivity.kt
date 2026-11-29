package com.saad.musicu

import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import android.content.ContentResolver
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay

private data class Song(val uri: String, val title: String)
private data class Palette(val name: String, val seed: Color)
private val palettes = listOf(
    Palette("Peach", Color(0xFFB85F48)), Palette("Blue", Color(0xFF1769E8)),
    Palette("Ocean", Color(0xFF007C83)), Palette("Sage", Color(0xFF527A62)),
    Palette("Rose", Color(0xFFB94D78)), Palette("Amber", Color(0xFFB66A16))
)
private val PeachBg = Color(0xFFF7D8CF)
private val PeachSurface = Color(0xFFF5E2DC)
private val DeepBrown = Color(0xFF402622)
private val SoftPeach = Color(0xFFFFA77F)

class MainActivity : ComponentActivity() {
    private lateinit var player: ExoPlayer
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        player = ExoPlayer.Builder(this).build()
        val prefs = getSharedPreferences("musicu_v2", MODE_PRIVATE)
        val savedSongs = prefs.getStringSet("songs", emptySet()).orEmpty().map { it.split("|", limit = 2) }
            .filter { it.size == 2 }.map { Song(it[0], it[1]) }
        setContent {
            MusicUApp(player, savedSongs, prefs.getString("palette", "Peach") ?: "Peach",
                prefs.getBoolean("dynamic", false),
                { songs -> prefs.edit().putStringSet("songs", songs.map { "${it.uri}|${it.title}" }.toSet()).apply() },
                { prefs.edit().putString("palette", it).apply() },
                { prefs.edit().putBoolean("dynamic", it).apply() })
        }
    }
    override fun onDestroy() { if (::player.isInitialized) player.release(); super.onDestroy() }
}

private fun displayName(resolver: ContentResolver, uri: Uri): String {
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) { val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (i >= 0) return c.getString(i).substringBeforeLast('.', c.getString(i)) }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "Unknown audio"
}

@Composable
private fun MusicUApp(player: ExoPlayer, initialSongs: List<Song>, initialPalette: String, initialDynamic: Boolean,
    onSaveSongs: (List<Song>) -> Unit, onSavePalette: (String) -> Unit, onSaveDynamic: (Boolean) -> Unit) {
    val context = LocalContext.current
    var songs by remember { mutableStateOf(initialSongs) }
    var paletteName by remember { mutableStateOf(initialPalette) }
    var dynamic by remember { mutableStateOf(initialDynamic) }
    var tab by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf("") }
    var currentUri by remember { mutableStateOf<String?>(player.currentMediaItem?.localConfiguration?.uri?.toString()) }
    var playing by remember { mutableStateOf(player.isPlaying) }
    var duration by remember { mutableLongStateOf(0L) }
    var position by remember { mutableLongStateOf(0L) }
    var showPlayer by remember { mutableStateOf(false) }
    var blurEnabled by remember { mutableStateOf(true) }
    var dragging by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val added = uris.mapNotNull { uri -> runCatching {
            context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            Song(uri.toString(), displayName(context.contentResolver, uri))
        }.getOrNull() }
        if (added.isNotEmpty()) { val merged = (songs + added).distinctBy { it.uri }; songs = merged; onSaveSongs(merged) }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { currentUri = mediaItem?.localConfiguration?.uri?.toString() }
            override fun onPlaybackStateChanged(playbackState: Int) { duration = player.duration.coerceAtLeast(0L) }
        }
        player.addListener(listener); onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(player) { while (true) { if (!dragging) position = player.currentPosition.coerceAtLeast(0L); duration = player.duration.coerceAtLeast(0L); delay(350) } }
    val seed = palettes.firstOrNull { it.name == paletteName }?.seed ?: SoftPeach
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val scheme = when {
        dynamic && android.os.Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme(primary = seed, background = Color(0xFF211917), surface = Color(0xFF352522), onSurface = Color(0xFFFFEDE6))
        else -> lightColorScheme(primary = seed, onPrimary = Color.White, secondary = DeepBrown, background = PeachBg,
            surface = PeachSurface, surfaceVariant = Color(0xFFECCDC3), primaryContainer = Color(0xFFFFB99D),
            onPrimaryContainer = DeepBrown, onSurface = DeepBrown, onSurfaceVariant = Color(0xFF765B54))
    }
    MaterialTheme(colorScheme = scheme) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(scheme.background, scheme.surface)))) {
            if (blurEnabled) {
                Box(Modifier.align(Alignment.TopEnd).offset(45.dp, 35.dp).size(190.dp).blur(36.dp).alpha(.28f).background(SoftPeach, CircleShape))
                Box(Modifier.align(Alignment.BottomStart).offset((-45).dp, (-55).dp).size(170.dp).blur(34.dp).alpha(.20f).background(Color(0xFFB96F81), CircleShape))
            }
            if (showPlayer) {
                PlayerScreen(current = songs.firstOrNull { it.uri == currentUri }, playing, position, duration,
                    onBack = { showPlayer = false }, onToggle = { if (player.isPlaying) player.pause() else player.play() },
                    onSeek = { player.seekTo(it); position = it }, onNext = { if (player.hasNextMediaItem()) player.seekToNextMediaItem() },
                    onPrevious = { if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem() })
            } else {
                Scaffold(containerColor = Color.Transparent,
                    bottomBar = {
                        Column {
                            val current = songs.firstOrNull { it.uri == currentUri }
                            if (current != null) MiniPlayer(current, playing, position, duration, { showPlayer = true }, { if (player.isPlaying) player.pause() else player.play() })
                            NavigationBar(containerColor = scheme.surface.copy(alpha = .92f), tonalElevation = 0.dp) {
                                listOf("Home", "Search", "Library", "Settings").forEachIndexed { index, label ->
                                    val icon = when (index) { 0 -> Icons.Default.Home; 1 -> Icons.Default.Search; 2 -> Icons.Default.LibraryMusic; else -> Icons.Default.Settings }
                                    NavigationBarItem(selected = tab == index, onClick = { tab = index }, icon = { Icon(icon, label) }, label = { Text(label) })
                                }
                            }
                        }
                    }) { padding ->
                    when (tab) {
                        0 -> HomeScreen(Modifier.padding(padding), songs, currentUri, playing, position, duration,
                            onAdd = { picker.launch(arrayOf("audio/*")) }, onPlay = { playSong(player, it, songs); currentUri = it.uri },
                            onOpenPlayer = { showPlayer = true }, onToggle = { if (player.isPlaying) player.pause() else player.play() },
                            onSeek = { player.seekTo(it); position = it }, onLibrary = { tab = 2 })
                        1 -> SearchScreen(Modifier.padding(padding), songs, search, { search = it }, { playSong(player, it, songs); currentUri = it.uri })
                        2 -> LibraryScreen(Modifier.padding(padding), songs, currentUri, { picker.launch(arrayOf("audio/*")) },
                            { playSong(player, it, songs); currentUri = it.uri }, { song -> songs = songs.filterNot { it.uri == song.uri }; onSaveSongs(songs) })
                        else -> SettingsScreen(Modifier.padding(padding), paletteName, dynamic, blurEnabled,
                            { paletteName = it; onSavePalette(it) }, { dynamic = it; onSaveDynamic(it) }, { blurEnabled = it })
                    }
                }
            }
        }
    }
}

private fun playSong(player: ExoPlayer, song: Song, queue: List<Song>) {
    val index = queue.indexOfFirst { it.uri == song.uri }.coerceAtLeast(0)
    player.setMediaItems(queue.map { MediaItem.fromUri(it.uri) }, index, 0L); player.prepare(); player.play()
}

@Composable
private fun HomeScreen(modifier: Modifier, songs: List<Song>, currentUri: String?, playing: Boolean, position: Long, duration: Long,
    onAdd: () -> Unit, onPlay: (Song) -> Unit, onOpenPlayer: () -> Unit, onToggle: () -> Unit, onSeek: (Long) -> Unit, onLibrary: () -> Unit) {
    val current = songs.firstOrNull { it.uri == currentUri }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, top = 12.dp, end = 18.dp, bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("MusicU", Modifier.weight(1f), fontSize = 25.sp, fontWeight = FontWeight.Bold, color = DeepBrown)
                IconButton(onClick = onLibrary) { Icon(Icons.Default.Search, "Search", tint = DeepBrown) }
                IconButton(onClick = onAdd) { Icon(Icons.Default.MoreVert, "More", tint = DeepBrown) }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("♫ All Songs", "♟ Artists", "▣ Albums").forEachIndexed { i, label ->
                    Surface(shape = RoundedCornerShape(30.dp), color = if (i == 0) SoftPeach else Color.White.copy(alpha = .48f)) {
                        Text(label, Modifier.clickable { if (i == 0) onLibrary() }.padding(horizontal = 13.dp, vertical = 8.dp), color = DeepBrown, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        item {
            Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color.Transparent), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().height(142.dp).background(Brush.horizontalGradient(listOf(Color(0xFFB96852), Color(0xFFF4B69A)))), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(start = 17.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("MusicU", color = Color(0xFFFFD5C0), fontSize = 23.sp, fontWeight = FontWeight.Bold)
                        Text("Your Music.\nYour Way.", color = Color.White, fontSize = 14.sp, lineHeight = 17.sp)
                        Text("LISTEN YOUR WAY", color = Color(0xFFFFE5D8), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(Modifier.padding(13.dp).size(105.dp).clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Color(0xFFECA78C), Color(0xFF8C4C43)))), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.MusicNote, null, tint = Color(0xFF4B2924), modifier = Modifier.size(85.dp))
                        Icon(Icons.Default.PlayCircleFilled, null, tint = Color(0xFF4B2924), modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).size(29.dp))
                    }
                }
            }
        }
        item { Row(verticalAlignment = Alignment.CenterVertically) { Text("Recently Played", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = DeepBrown); Text("See all  →", Modifier.clickable(onClick = onLibrary), fontSize = 11.sp, color = DeepBrown) } }
        if (songs.isEmpty()) item { EmptyLibrary(onAdd) } else item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                songs.take(3).forEachIndexed { index, song ->
                    Column(Modifier.weight(1f).clickable { onPlay(song) }) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(15.dp)).background(Brush.linearGradient(when(index % 3) { 0 -> listOf(Color(0xFFFAAE91), Color(0xFF6E485C)); 1 -> listOf(Color(0xFF4E7F91), Color(0xFFF4B58D)); else -> listOf(Color(0xFF82916A), Color(0xFF493C58)) })), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Album, null, tint = Color.White.copy(alpha = .85f), modifier = Modifier.size(39.dp))
                            if (song.uri == currentUri) Icon(Icons.Default.PlayCircleFilled, null, tint = SoftPeach, modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp))
                        }
                        Text(song.title, Modifier.padding(top = 6.dp), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = DeepBrown)
                        Text("On this device", fontSize = 9.sp, color = Color(0xFF795F58))
                    }
                }
            }
        }
        item { Row(verticalAlignment = Alignment.CenterVertically) { Text("Your Playlists", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = DeepBrown); Text("See all  →", Modifier.clickable(onClick = onLibrary), fontSize = 11.sp, color = DeepBrown) } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                listOf("My Favorites" to Icons.Default.Favorite, "Chill Vibes" to Icons.Default.Spa).forEachIndexed { index, (name, icon) ->
                    Card(Modifier.weight(1f).clickable(onClick = onLibrary), shape = RoundedCornerShape(17.dp), colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = .56f))) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(31.dp).clip(RoundedCornerShape(10.dp)).background(if (index == 0) Color(0xFFFFD4D6) else Color(0xFFD8E6B8)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = if (index == 0) Color(0xFFC65F70) else Color(0xFF718C3D), modifier = Modifier.size(19.dp)) }
                            Column(Modifier.padding(start = 7.dp)) { Text(name, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = DeepBrown); Text("${songs.size} songs", fontSize = 9.sp, color = Color(0xFF795F58)) }
                        }
                    }
                }
            }
        }
        if (current != null) item { Text("Now playing · ${current.title}", color = DeepBrown, modifier = Modifier.clickable(onClick = onOpenPlayer), fontSize = 12.sp) }
    }
}

@Composable
private fun SearchScreen(modifier: Modifier, songs: List<Song>, query: String, onQuery: (String) -> Unit, onPlay: (Song) -> Unit) {
    val filtered = songs.filter { it.title.contains(query, ignoreCase = true) }
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 22.dp)) {
        Text("Search", fontSize = 28.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface.copy(alpha = .9f)).padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Search, null); Spacer(Modifier.width(10.dp))
            BasicTextField(query, onQuery, Modifier.weight(1f), singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), decorationBox = { inner -> if (query.isEmpty()) Text("Songs, artists, albums", color = MaterialTheme.colorScheme.onSurfaceVariant); inner() })
            if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Default.Close, "Clear") }
        }
        Spacer(Modifier.height(18.dp)); Text(if (query.isBlank()) "Your music" else "Search results", fontWeight = FontWeight.Bold, fontSize = 19.sp)
        if (filtered.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(if (songs.isEmpty()) "Add songs from your device to search them." else "No matching songs found.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) { items(filtered, key = { it.uri }) { SongRow(it, false, { onPlay(it) }) } }
    }
}

@Composable
private fun LibraryScreen(modifier: Modifier, songs: List<Song>, currentUri: String?, onAdd: () -> Unit, onPlay: (Song) -> Unit, onRemove: (Song) -> Unit) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        item { Row(verticalAlignment = Alignment.CenterVertically) { Text("Playlists", Modifier.weight(1f), fontSize = 25.sp, fontWeight = FontWeight.Bold, color = DeepBrown); IconButton(onClick = onAdd) { Icon(Icons.Default.Add, "Add songs", tint = DeepBrown) } } }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                listOf("My Favorites" to Icons.Default.Favorite, "Chill Vibes" to Icons.Default.Spa, "World of Music" to Icons.Default.Star, "Study Time" to Icons.Default.MusicNote, "Party Hits" to Icons.Default.AutoAwesome).forEachIndexed { i, pair ->
                    val tint = listOf(Color(0xFFC75E77), Color(0xFF7B9A42), Color(0xFFE6B83D), Color(0xFF9B68C5), Color(0xFF48A6C4))[i]
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(Color.White.copy(alpha = .55f)).clickable { songs.firstOrNull()?.let(onPlay) }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(39.dp).clip(RoundedCornerShape(13.dp)).background(tint.copy(alpha = .19f)), contentAlignment = Alignment.Center) { Icon(pair.second, null, tint = tint, modifier = Modifier.size(22.dp)) }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) { Text(pair.first, fontWeight = FontWeight.SemiBold, color = DeepBrown, fontSize = 13.sp); Text("${songs.size} songs", color = Color(0xFF795F58), fontSize = 10.sp) }
                        Icon(Icons.Default.MoreVert, "Playlist options", tint = DeepBrown)
                    }
                }
            }
        }
        item { Row(verticalAlignment = Alignment.CenterVertically) { Text("All Songs · ${songs.size}", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = DeepBrown); TextButton(onClick = onAdd) { Text("+ Add") } } }
        if (songs.isEmpty()) item { EmptyLibrary(onAdd) } else items(songs, key = { it.uri }) { song -> SongRow(song, song.uri == currentUri, { onPlay(song) }, { IconButton(onClick = { onRemove(song) }) { Icon(Icons.Default.Close, "Remove ${song.title}") } }) }
    }
}

@Composable
private fun EmptyLibrary(onAdd: () -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = .8f))) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Default.LibraryMusic, null, modifier = Modifier.size(42.dp), tint = MaterialTheme.colorScheme.primary)
            Text("Your library is waiting", fontWeight = FontWeight.SemiBold); Text("Choose audio files from your phone to start listening.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = onAdd) { Text("Choose music") }
        }
    }
}

@Composable
private fun SongRow(song: Song, selected: Boolean, onClick: () -> Unit, trailing: @Composable (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = .65f) else MaterialTheme.colorScheme.surface.copy(alpha = .48f)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) { Icon(Icons.Default.MusicNote, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) { Text(song.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(if (selected) "Now playing" else "Audio file", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (trailing != null) trailing() else IconButton(onClick = onClick) { Icon(Icons.Default.PlayArrow, "Play ${song.title}") }
    }
}

@Composable
private fun MiniPlayer(song: Song, playing: Boolean, position: Long, duration: Long, onOpen: () -> Unit, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surface.copy(alpha = .94f)).clickable(onClick = onOpen).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(SoftPeach, Color(0xFF8C596F)))), contentAlignment = Alignment.Center) { Icon(Icons.Default.MusicNote, null, tint = DeepBrown) }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) { Text(song.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("MusicU", style = MaterialTheme.typography.bodySmall) }
        IconButton(onClick = onToggle) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pause" else "Play") }
        IconButton(onClick = onOpen) { Icon(Icons.Default.KeyboardArrowUp, "Open player") }
    }
}

@Composable
private fun PlayerScreen(current: Song?, playing: Boolean, position: Long, duration: Long, onBack: () -> Unit, onToggle: () -> Unit, onSeek: (Long) -> Unit, onNext: () -> Unit, onPrevious: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF9B625C), Color(0xFF4A3039), Color(0xFF241F2A))))) {
        Box(Modifier.align(Alignment.TopEnd).offset(45.dp, 20.dp).size(220.dp).blur(55.dp).background(Color(0xFFFFB18D).copy(alpha = .25f), CircleShape))
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 15.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back", tint = Color.White) }; Spacer(Modifier.weight(1f)); Text("Now Playing", color = Color.White, fontWeight = FontWeight.Medium); Spacer(Modifier.weight(1f)); Icon(Icons.Default.MoreVert, "More", tint = Color.White) }
            Spacer(Modifier.weight(.65f))
            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(listOf(Color(0xFFFFB38E), Color(0xFF74516D), Color(0xFF334C69)))), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Waves, null, tint = Color.White.copy(alpha = .28f), modifier = Modifier.size(190.dp))
                Icon(Icons.Default.MusicNote, null, tint = Color.White, modifier = Modifier.size(100.dp))
            }
            Spacer(Modifier.weight(.65f))
            Text(current?.title ?: "Nothing playing", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("MusicU", color = Color.White.copy(alpha = .7f), fontSize = 13.sp)
            Spacer(Modifier.height(17.dp))
            Slider(value = if (duration > 0) position.coerceIn(0, duration).toFloat() else 0f, onValueChange = { onSeek(it.toLong()) }, valueRange = 0f..duration.coerceAtLeast(1L).toFloat(), enabled = current != null, colors = SliderDefaults.colors(thumbColor = SoftPeach, activeTrackColor = SoftPeach, inactiveTrackColor = Color.White.copy(alpha = .28f)))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(formatTime(position), color = Color.White.copy(alpha = .75f), fontSize = 10.sp); Text(formatTime(duration), color = Color.White.copy(alpha = .75f), fontSize = 10.sp) }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onPrevious, enabled = current != null) { Icon(Icons.Default.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(32.dp)) }
                FilledIconButton(onClick = onToggle, enabled = current != null, modifier = Modifier.size(66.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = SoftPeach, contentColor = DeepBrown)) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pause" else "Play", modifier = Modifier.size(35.dp)) }
                IconButton(onClick = onNext, enabled = current != null) { Icon(Icons.Default.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(32.dp)) }
            }
            Spacer(Modifier.weight(.8f))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = .12f)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.QueueMusic, null, tint = Color.White); Text("Up Next · Song queue", Modifier.weight(1f).padding(start = 10.dp), color = Color.White, fontSize = 12.sp); Icon(Icons.Default.ChevronRight, null, tint = Color.White) }
        }
    }
}

@Composable
private fun SettingsScreen(modifier: Modifier, selectedPalette: String, dynamic: Boolean, blur: Boolean, onPalette: (String) -> Unit, onDynamic: (Boolean) -> Unit, onBlur: (Boolean) -> Unit) {
    val dynamicSupported = android.os.Build.VERSION.SDK_INT >= 31
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp, 22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Text("Settings", fontSize = 28.sp, fontWeight = FontWeight.Bold); Text("Make MusicU feel like yours.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item {
            Text("Appearance", fontWeight = FontWeight.SemiBold, fontSize = 18.sp); SettingsCard {
                SettingSwitch("Dynamic color", "Use colors from your wallpaper", dynamic && dynamicSupported, { onDynamic(it) }, dynamicSupported)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
                SettingSwitch("Blur Effects", "Lightweight Blur", blur, onBlur)
                Text("Color theme", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) { palettes.forEach { p -> Box(Modifier.weight(1f).height(38.dp).clip(CircleShape).background(p.seed).clickable { onPalette(p.name) }, contentAlignment = Alignment.Center) { if (selectedPalette == p.name && !dynamic) Icon(Icons.Default.Check, null, tint = Color.White) } } }
            }
        }
        item {
            Text("Playback", fontWeight = FontWeight.SemiBold, fontSize = 18.sp); SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.GraphicEq, null); Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text("Gapless Playback", fontWeight = FontWeight.Medium); Text("Seamless track transitions", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; Text("On", color = MaterialTheme.colorScheme.primary) }
                Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Tune, null); Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text("Crossfade", fontWeight = FontWeight.Medium); Text("Off", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; Icon(Icons.Default.ChevronRight, null) }
            }
        }
        item {
            Text("About", fontWeight = FontWeight.SemiBold, fontSize = 18.sp); SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(58.dp).clip(CircleShape).background(SoftPeach), contentAlignment = Alignment.Center) { Icon(Icons.Default.MusicNote, null, tint = DeepBrown, modifier = Modifier.size(36.dp)) }
                    Column(Modifier.weight(1f).padding(start = 14.dp)) { Text("MusicU", fontSize = 20.sp, fontWeight = FontWeight.Bold); Text("Made by saad", color = MaterialTheme.colorScheme.onSurfaceVariant); Text("Version 2.0", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f)); Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Info, null); Text("Open Source Licenses", Modifier.weight(1f).padding(start = 12.dp)); Icon(Icons.Default.ChevronRight, null) }; Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Security, null); Text("Privacy Policy", Modifier.weight(1f).padding(start = 12.dp)); Icon(Icons.Default.ChevronRight, null) }
            }
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = .86f))) { Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(15.dp), content = content) }
}

@Composable
private fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.Medium); Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; Switch(checked, onChange, enabled = enabled) }
}

private fun formatTime(ms: Long): String { val s = (ms.coerceAtLeast(0L) / 1000L).toInt(); return "%d:%02d".format(s / 60, s % 60) }
