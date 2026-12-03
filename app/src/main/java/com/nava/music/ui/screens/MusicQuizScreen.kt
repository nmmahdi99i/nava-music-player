package com.nava.music.ui.screens

import android.graphics.Paint
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nava.music.domain.model.AudioFolder
import com.nava.music.domain.model.PlaybackSource
import com.nava.music.domain.model.PlaybackSourceType
import com.nava.music.domain.model.Track
import com.nava.music.domain.model.UserPlaylist
import com.nava.music.playback.QuizAudioEngine
import com.nava.music.ui.components.AnimatedEqualizer
import com.nava.music.ui.components.NavaQuizIcon
import com.nava.music.ui.components.TrackArtworkImage
import com.nava.music.ui.theme.LocalStrings
import com.nava.music.ui.theme.bidiSafeText
import com.nava.music.ui.theme.navaGlassCard
import com.nava.music.ui.viewmodel.MainViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private sealed interface QuizSourceOption {
    data object AllTracks : QuizSourceOption
    data object Favorites : QuizSourceOption
    data class Playlist(val playlist: UserPlaylist) : QuizSourceOption
    data class Folder(val folder: AudioFolder) : QuizSourceOption
}

private enum class QuizStage { LOBBY, PLAYING, GAME_OVER }
private enum class RoundOutcome { NONE, CORRECT, WRONG, TIMEOUT }

private data class QuizChoice(
    val trackId: Long,
    val displayTitle: String,
    val displayArtist: String,
    val isCorrect: Boolean
)

private data class QuizQuestion(
    val track: Track,
    val choices: List<QuizChoice>
)

private data class QuizRoundHistoryItem(
    val track: Track,
    val guessedCorrectly: Boolean
)

private data class EmojiParticle(
    val emoji: String,
    val startXFrac: Float,
    val startYFrac: Float,
    val vx: Float,
    val vy: Float,
    val sizeSp: Float
)

private object QuizTrackFilter {
    private const val MIN_DURATION_MS = 45_000L
    private const val MAX_DURATION_MS = 12L * 60_000L

    private val JUNK_PREFIXES = listOf(
        "aud-", "aud_", "ptt-", "ptt_", "wa0", "voice", "call", "recording",
        "record_", "rec_", "audio_", "audio-", "memo", "whatsapp", "telegram",
        "img_", "vid_", "track 0", "track0", "track_", "unknown", "new recording"
    )
    private val EXTENSION_REGEX = Regex("\\.(mp3|m4a|wav|flac|ogg|aac|opus|wma)$", RegexOption.IGNORE_CASE)
    private val NOISE_TAGS_REGEX = Regex(
        "(\\[[^\\]]*(320|128|192|kbps|mp3|official|music|video|audio|hd|hq|lyrics|download|ir|com)[^\\]]*]|" +
            "\\([^\\)]*(320|128|192|kbps|mp3|official|music|video|audio|hd|hq|lyrics|download|ir|com)[^\\)]*\\)|" +
            "\\b(320|192|128)\\s*kbps\\b|\\b320\\b)",
        RegexOption.IGNORE_CASE
    )
    private val MULTI_SPACE_REGEX = Regex("\\s+")

    fun cleanTitle(raw: String): String {
        var s = raw.trim()
        s = EXTENSION_REGEX.replace(s, "")
        s = NOISE_TAGS_REGEX.replace(s, "")
        s = s.replace('_', ' ')
        s = MULTI_SPACE_REGEX.replace(s, " ").trim(' ', '-', '.', '|')
        return s.ifBlank { raw.trim() }
    }

    fun cleanArtist(raw: String): String {
        val t = raw.trim()
        return if (t.isBlank() ||
            t.equals("<unknown>", ignoreCase = true) ||
            t.equals("unknown", ignoreCase = true) ||
            t.equals("unknown artist", ignoreCase = true)
        ) "" else t
    }

    fun isEligible(track: Track): Boolean {
        if (track.durationMs !in MIN_DURATION_MS..MAX_DURATION_MS) return false
        val rawLower = track.title.trim().lowercase()
        if (JUNK_PREFIXES.any { rawLower.startsWith(it) }) return false
        return cleanTitle(track.title).count { it.isLetter() } >= 2
    }

    fun filterEligible(tracks: List<Track>): List<Track> = tracks.filter { isEligible(it) }
}

private const val MAX_LIVES = 3
private const val QUESTION_TIME_MS = 10_000L
private const val POST_CORRECT_PLAY_MS = 5_000L
private const val POST_WRONG_WAIT_MS = 2_400L

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MusicQuizScreen(
    viewModel: MainViewModel,
    allTracks: List<Track>,
    favoriteTracks: List<Track>,
    userPlaylists: List<UserPlaylist>,
    folders: List<AudioFolder>,
    bottomContentPadding: PaddingValues,
    onQuizActiveChanged: (Boolean) -> Unit,
    onOpenSettings: () -> Unit
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val highScore by viewModel.quizHighScore.collectAsStateWithLifecycle()
    val bestStreak by viewModel.quizBestStreak.collectAsStateWithLifecycle()

    val audioEngine = remember { QuizAudioEngine(context) }
    DisposableEffect(Unit) {
        onDispose {
            onQuizActiveChanged(false)
            audioEngine.release()
        }
    }

    var stage by remember { mutableStateOf(QuizStage.LOBBY) }
    var selectedSource by remember { mutableStateOf<QuizSourceOption>(QuizSourceOption.AllTracks) }
    var sourceTracks by remember { mutableStateOf<List<Track>>(allTracks) }

    LaunchedEffect(selectedSource, allTracks, favoriteTracks) {
        sourceTracks = when (val src = selectedSource) {
            QuizSourceOption.AllTracks -> allTracks
            QuizSourceOption.Favorites -> favoriteTracks
            is QuizSourceOption.Playlist -> viewModel.observePlaylistTracks(src.playlist.id).first()
            is QuizSourceOption.Folder -> viewModel.observeFolderTracks(src.folder.relativePath).first()
        }
    }

    val eligibleTracks = remember(sourceTracks) { QuizTrackFilter.filterEligible(sourceTracks) }
    val distinctTitleCount = remember(eligibleTracks) {
        eligibleTracks.map { QuizTrackFilter.cleanTitle(it.title).lowercase() }.distinct().size
    }

    var gamePool by remember { mutableStateOf<List<Track>>(emptyList()) }
    var usedTrackIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var currentQuestion by remember { mutableStateOf<QuizQuestion?>(null) }
    var isFindingAudio by remember { mutableStateOf(false) }
    var lives by remember { mutableIntStateOf(MAX_LIVES) }
    var score by remember { mutableIntStateOf(0) }
    var streak by remember { mutableIntStateOf(0) }
    var sessionBestStreak by remember { mutableIntStateOf(0) }
    var correctCount by remember { mutableIntStateOf(0) }
    var isNewRecord by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf(RoundOutcome.NONE) }
    var selectedChoiceId by remember { mutableStateOf<Long?>(null) }
    var timeRemainingMs by remember { mutableLongStateOf(QUESTION_TIME_MS) }
    var postAnswerRemainingMs by remember { mutableLongStateOf(0L) }
    val roundHistory = remember { mutableStateListOf<QuizRoundHistoryItem>() }
    val hiddenInSession = remember { mutableStateListOf<Long>() }

    val shakeOffsetX = remember { Animatable(0f) }
    var burstParticles by remember { mutableStateOf<List<EmojiParticle>>(emptyList()) }
    val burstProgress = remember { Animatable(1f) }
    var activeTimerJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(stage) {
        onQuizActiveChanged(stage == QuizStage.PLAYING)
    }

    fun exitToLobby() {
        activeTimerJob?.cancel()
        audioEngine.stop()
        stage = QuizStage.LOBBY
    }

    BackHandler(enabled = stage != QuizStage.LOBBY) {
        exitToLobby()
    }

    fun triggerEmojiBurst(isHappy: Boolean) {
        val emojis = if (isHappy) listOf("🔥", "🎉", "🎵", "✨", "🥳", "🎧", "⚡")
        else listOf("💔", "😅", "😢", "😵‍💫", "🫠", "😬")
        val count = if (isHappy) 22 else 14
        burstParticles = List(count) {
            val angle = if (isHappy) Random.nextDouble(-PI * 0.85, -PI * 0.15)
            else Random.nextDouble(PI * 0.25, PI * 0.75)
            val speed = if (isHappy) Random.nextFloat() * 0.55f + 0.35f else Random.nextFloat() * 0.32f + 0.18f
            EmojiParticle(
                emoji = emojis.random(),
                startXFrac = if (isHappy) 0.5f + Random.nextFloat() * 0.34f - 0.17f else Random.nextFloat() * 0.82f + 0.09f,
                startYFrac = if (isHappy) 0.52f else 0.14f + Random.nextFloat() * 0.12f,
                vx = (cos(angle) * speed).toFloat(),
                vy = (sin(angle) * speed).toFloat(),
                sizeSp = Random.nextFloat() * 14f + 22f
            )
        }
        scope.launch {
            burstProgress.snapTo(0f)
            burstProgress.animateTo(1f, animationSpec = tween(1_350, easing = LinearEasing))
        }
    }

    fun triggerWrongShake() {
        scope.launch {
            for (target in listOf(-18f, 18f, -14f, 14f, -8f, 8f, 0f)) {
                shakeOffsetX.animateTo(target, animationSpec = tween(42))
            }
        }
    }

    fun buildNextQuestion(pool: List<Track>, alreadyUsed: Set<Long>): QuizQuestion? {
        val activePool = pool.filterNot { it.id in hiddenInSession }
        if (activePool.size < 4) return null
        val candidates = activePool.filterNot { it.id in alreadyUsed }.ifEmpty { activePool }
        val target = candidates.random()
        val targetClean = QuizTrackFilter.cleanTitle(target.title)

        val distractors = activePool
            .asSequence()
            .filter { it.id != target.id }
            .shuffled()
            .distinctBy { QuizTrackFilter.cleanTitle(it.title).lowercase() }
            .filter { !QuizTrackFilter.cleanTitle(it.title).equals(targetClean, ignoreCase = true) }
            .take(3)
            .toList()
        if (distractors.size < 3) return null

        val choices = (listOf(
            QuizChoice(target.id, targetClean, QuizTrackFilter.cleanArtist(target.artist), true)
        ) + distractors.map { d ->
            QuizChoice(d.id, QuizTrackFilter.cleanTitle(d.title), QuizTrackFilter.cleanArtist(d.artist), false)
        }).shuffled()

        return QuizQuestion(track = target, choices = choices)
    }

    lateinit var launchNextRound: () -> Unit

    fun finishGame() {
        activeTimerJob?.cancel()
        audioEngine.stop()
        isNewRecord = viewModel.recordQuizResult(score = score, bestStreak = sessionBestStreak)
        stage = QuizStage.GAME_OVER
    }

    fun handleAnswer(choice: QuizChoice?) {
        if (outcome != RoundOutcome.NONE) return
        val q = currentQuestion ?: return
        activeTimerJob?.cancel()
        selectedChoiceId = choice?.trackId

        if (choice?.isCorrect == true) {
            outcome = RoundOutcome.CORRECT
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            streak++
            if (streak > sessionBestStreak) sessionBestStreak = streak
            correctCount++
            val speedBonus = ((timeRemainingMs / 1_000L).toInt() * 12).coerceAtLeast(0)
            val streakBonus = (streak - 1).coerceAtLeast(0) * 25
            score += 100 + speedBonus + streakBonus
            roundHistory.add(0, QuizRoundHistoryItem(q.track, guessedCorrectly = true))
            triggerEmojiBurst(isHappy = true)

            postAnswerRemainingMs = POST_CORRECT_PLAY_MS
            activeTimerJob = scope.launch {
                var rem = POST_CORRECT_PLAY_MS
                while (rem > 0L) {
                    delay(50L)
                    rem = (rem - 50L).coerceAtLeast(0L)
                    postAnswerRemainingMs = rem
                }
                launchNextRound()
            }
        } else {
            outcome = if (choice == null) RoundOutcome.TIMEOUT else RoundOutcome.WRONG
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            streak = 0
            lives = (lives - 1).coerceAtLeast(0)
            roundHistory.add(0, QuizRoundHistoryItem(q.track, guessedCorrectly = false))
            triggerWrongShake()
            triggerEmojiBurst(isHappy = false)

            postAnswerRemainingMs = POST_WRONG_WAIT_MS
            activeTimerJob = scope.launch {
                delay(1_100L)
                audioEngine.pause()
                var rem = (POST_WRONG_WAIT_MS - 1_100L).coerceAtLeast(600L)
                while (rem > 0L) {
                    delay(50L)
                    rem = (rem - 50L).coerceAtLeast(0L)
                    postAnswerRemainingMs = rem
                }
                if (lives <= 0) finishGame() else launchNextRound()
            }
        }
    }

    launchNextRound = {
        activeTimerJob?.cancel()
        if (lives <= 0) {
            finishGame()
        } else {
            val nextQ = buildNextQuestion(gamePool, usedTrackIds)
            if (nextQ == null) {
                finishGame()
            } else {
                usedTrackIds = if (usedTrackIds.size >= gamePool.size - 1) {
                    setOf(nextQ.track.id)
                } else {
                    usedTrackIds + nextQ.track.id
                }
                currentQuestion = nextQ
                outcome = RoundOutcome.NONE
                selectedChoiceId = null
                timeRemainingMs = QUESTION_TIME_MS
                postAnswerRemainingMs = 0L
                isFindingAudio = true

                audioEngine.playSmartSnippet(
                    track = nextQ.track,
                    onAudioReady = {
                        if (stage != QuizStage.PLAYING || currentQuestion?.track?.id != nextQ.track.id) {
                            return@playSmartSnippet
                        }
                        isFindingAudio = false
                        activeTimerJob?.cancel()
                        activeTimerJob = scope.launch {
                            var rem = QUESTION_TIME_MS
                            while (rem > 0L && outcome == RoundOutcome.NONE) {
                                delay(50L)
                                rem = (rem - 50L).coerceAtLeast(0L)
                                timeRemainingMs = rem
                            }
                            if (outcome == RoundOutcome.NONE) handleAnswer(null)
                        }
                    },
                    onError = {
                        if (stage == QuizStage.PLAYING) launchNextRound()
                    }
                )
            }
        }
    }

    fun startNewSurvivalGame() {
        val cleanPool = QuizTrackFilter.filterEligible(sourceTracks).filterNot { it.id in hiddenInSession }
        if (cleanPool.map { QuizTrackFilter.cleanTitle(it.title).lowercase() }.distinct().size < 4) {
            viewModel.emitMessage(strings.quizNotEnoughTracks)
            return
        }
        viewModel.pauseMainPlaybackForQuiz()
        gamePool = cleanPool
        usedTrackIds = emptySet()
        lives = MAX_LIVES
        score = 0
        streak = 0
        sessionBestStreak = 0
        correctCount = 0
        isNewRecord = false
        outcome = RoundOutcome.NONE
        selectedChoiceId = null
        roundHistory.clear()
        stage = QuizStage.PLAYING
        launchNextRound()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (stage) {
            QuizStage.LOBBY -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    TopAppBar(
                        title = {
                            Text(
                                text = strings.quizTitle,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        },
                        actions = {
                            IconButton(onClick = onOpenSettings) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = strings.settings,
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp)
                            .padding(bottom = bottomContentPadding.calculateBottomPadding() + 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        val heroShape = RoundedCornerShape(24.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(heroShape)
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            Color(0xD96D28D9),
                                            Color(0xD94F46E5),
                                            Color(0xCC0284C7)
                                        )
                                    )
                                )
                                .border(1.dp, Color.White.copy(alpha = 0.25f), heroShape)
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(62.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White.copy(alpha = 0.20f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = NavaQuizIcon,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = strings.quizTitle,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = strings.quizSubtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.90f),
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(16.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                QuizRecordPill(
                                    label = strings.quizHighScore,
                                    value = highScore.toString(),
                                    icon = Icons.Rounded.EmojiEvents,
                                    accent = Color(0xFFFBBF24),
                                    modifier = Modifier.weight(1f)
                                )
                                QuizRecordPill(
                                    label = strings.quizBestStreak,
                                    value = bestStreak.toString(),
                                    icon = Icons.Rounded.LocalFireDepartment,
                                    accent = Color(0xFFFB7185),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navaGlassCard(shape = RoundedCornerShape(22.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = strings.quizSelectSource,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                FilterChip(
                                    selected = selectedSource == QuizSourceOption.AllTracks,
                                    onClick = { selectedSource = QuizSourceOption.AllTracks },
                                    label = { Text(strings.quizSourceAll) }
                                )
                                if (favoriteTracks.isNotEmpty()) {
                                    FilterChip(
                                        selected = selectedSource == QuizSourceOption.Favorites,
                                        onClick = { selectedSource = QuizSourceOption.Favorites },
                                        label = { Text(strings.favorites) }
                                    )
                                }
                                userPlaylists.filter { it.trackCount >= 4 }.forEach { pl ->
                                    val isSelected = (selectedSource as? QuizSourceOption.Playlist)?.playlist?.id == pl.id
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { selectedSource = QuizSourceOption.Playlist(pl) },
                                        label = { Text(bidiSafeText(pl.name), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    )
                                }
                                folders.filter { it.trackCount >= 4 }.take(6).forEach { folder ->
                                    val isSelected = (selectedSource as? QuizSourceOption.Folder)?.folder?.relativePath == folder.relativePath
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { selectedSource = QuizSourceOption.Folder(folder) },
                                        label = { Text(bidiSafeText(folder.displayName), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    )
                                }
                            }

                            Text(
                                text = if (distinctTitleCount >= 4) {
                                    strings.quizReadyCount(eligibleTracks.size)
                                } else {
                                    strings.quizNotEnoughTracks
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (distinctTitleCount >= 4) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.error
                                }
                            )
                        }

                        Button(
                            onClick = { startNewSurvivalGame() },
                            enabled = distinctTitleCount >= 4,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = strings.quizStartButton,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            QuizStage.PLAYING -> {
                val q = currentQuestion
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { translationX = shakeOffsetX.value }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(onClick = { exitToLobby() }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = strings.close,
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            for (i in 1..MAX_LIVES) {
                                val alive = i <= lives
                                val heartScale by animateFloatAsState(
                                    targetValue = if (alive) 1f else 0.78f,
                                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                    label = "heart_$i"
                                )
                                Icon(
                                    imageVector = if (alive) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = null,
                                    tint = if (alive) Color(0xFFF43F5E) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                    modifier = Modifier
                                        .size(24.dp)
                                        .graphicsLayer {
                                            scaleX = heartScale
                                            scaleY = heartScale
                                        }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .navaGlassCard(shape = RoundedCornerShape(50))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${strings.quizScore}: $score",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            if (streak >= 2) {
                                Text(
                                    text = "🔥$streak",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFFFB923C),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    val timeFrac = (timeRemainingMs.toFloat() / QUESTION_TIME_MS.toFloat()).coerceIn(0f, 1f)
                    val timerColor by animateColorAsState(
                        targetValue = when {
                            outcome == RoundOutcome.CORRECT -> Color(0xFF10B981)
                            outcome == RoundOutcome.WRONG || outcome == RoundOutcome.TIMEOUT -> Color(0xFFEF4444)
                            timeFrac < 0.28f -> Color(0xFFEF4444)
                            timeFrac < 0.50f -> Color(0xFFF59E0B)
                            else -> MaterialTheme.colorScheme.primary
                        },
                        label = "quizTimerColor"
                    )

                    LinearProgressIndicator(
                        progress = { if (isFindingAudio) 1f else timeFrac },
                        color = timerColor,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    val isRevealed = outcome != RoundOutcome.NONE
                    Box(
                        modifier = Modifier
                            .size(182.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .border(
                                width = 1.6.dp,
                                color = when (outcome) {
                                    RoundOutcome.CORRECT -> Color(0xFF10B981)
                                    RoundOutcome.WRONG, RoundOutcome.TIMEOUT -> Color(0xFFEF4444)
                                    RoundOutcome.NONE -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                },
                                shape = RoundedCornerShape(28.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        val artModifier = if (!isRevealed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Modifier.fillMaxSize().blur(26.dp)
                        } else {
                            Modifier.fillMaxSize()
                        }

                        TrackArtworkImage(
                            track = q?.track,
                            cornerRadius = 28.dp,
                            shadowElevation = 0.dp,
                            iconSize = 60.dp,
                            decodeSizePx = 420,
                            modifier = artModifier
                        )

                        if (!isRevealed) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.radialGradient(
                                            colors = listOf(
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f),
                                                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)
                                            )
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    if (isFindingAudio) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(34.dp),
                                            strokeWidth = 3.dp
                                        )
                                    } else {
                                        Text(
                                            text = "?",
                                            fontSize = 46.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        AnimatedEqualizer(
                                            isPlaying = true,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    AnimatedContent(targetState = outcome, label = "quizFeedback") { curOutcome ->
                        val feedbackText = when (curOutcome) {
                            RoundOutcome.NONE -> if (isFindingAudio) strings.quizFindingAudio else strings.quizListening
                            RoundOutcome.CORRECT -> "${strings.quizCorrectFeedback} 🎉"
                            RoundOutcome.WRONG -> "${strings.quizWrongFeedback} 😅"
                            RoundOutcome.TIMEOUT -> "${strings.quizTimeoutFeedback} ⏰"
                        }
                        val feedbackColor = when (curOutcome) {
                            RoundOutcome.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
                            RoundOutcome.CORRECT -> Color(0xFF10B981)
                            RoundOutcome.WRONG, RoundOutcome.TIMEOUT -> Color(0xFFF87171)
                        }
                        Text(
                            text = feedbackText,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = feedbackColor,
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        val choiceShape = RoundedCornerShape(16.dp)
                        q?.choices.orEmpty().forEach { choice ->
                            val isSelected = selectedChoiceId == choice.trackId
                            val showHighlightBorder = outcome != RoundOutcome.NONE && (choice.isCorrect || isSelected)
                            val highlightBorderColor = when {
                                choice.isCorrect -> Color(0xFF10B981)
                                else -> Color(0xFFEF4444)
                            }
                            val bgTint = when {
                                outcome == RoundOutcome.NONE -> null
                                choice.isCorrect -> Color(0xFF10B981)
                                isSelected && !choice.isCorrect -> Color(0xFFEF4444)
                                else -> null
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navaGlassCard(
                                        shape = choiceShape,
                                        borderWidth = 0.85.dp,
                                        tint = bgTint
                                    )
                                    .then(
                                        if (showHighlightBorder) {
                                            Modifier.border(1.6.dp, highlightBorderColor, choiceShape)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .clickable(enabled = outcome == RoundOutcome.NONE && !isFindingAudio) {
                                        handleAnswer(choice)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = bidiSafeText(choice.displayTitle),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (choice.displayArtist.isNotBlank()) {
                                        Text(
                                            text = bidiSafeText(choice.displayArtist),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (outcome != RoundOutcome.NONE) {
                                    if (choice.isCorrect) {
                                        Text(text = "✅", fontSize = 18.sp)
                                    } else if (isSelected) {
                                        Text(text = "❌", fontSize = 18.sp)
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    if (outcome != RoundOutcome.NONE && q != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    hiddenInSession.add(q.track.id)
                                    viewModel.hideTrack(q.track)
                                    if (lives <= 0) finishGame() else launchNextRound()
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.height(46.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VisibilityOff,
                                    contentDescription = strings.hideTrack,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.quizHideTrackShort)
                            }

                            Button(
                                onClick = {
                                    if (lives <= 0) finishGame() else launchNextRound()
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                            ) {
                                val secLeft = ((postAnswerRemainingMs + 999L) / 1_000L).coerceAtLeast(1L)
                                val label = if (outcome == RoundOutcome.CORRECT) {
                                    "${strings.quizNext} (${secLeft}s)"
                                } else {
                                    strings.quizContinue
                                }
                                Text(label, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            QuizStage.GAME_OVER -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp)
                        .padding(top = 14.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navaGlassCard(shape = RoundedCornerShape(24.dp))
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (isNewRecord) "🏆" else if (correctCount >= 5) "🎧" else "😅",
                            fontSize = 44.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = strings.quizGameOver,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (isNewRecord) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color(0xFFF59E0B).copy(alpha = 0.22f)
                            ) {
                                Text(
                                    text = "🎉 ${strings.quizNewRecord}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFFFBBF24),
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            SummaryStatColumn(strings.quizScore, score.toString(), MaterialTheme.colorScheme.primary)
                            SummaryStatColumn(strings.quizCorrectAnswers, correctCount.toString(), Color(0xFF10B981))
                            SummaryStatColumn(strings.quizBestStreak, sessionBestStreak.toString(), Color(0xFFFB923C))
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { exitToLobby() },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text(strings.quizChangeSource, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Button(
                                onClick = { startNewSurvivalGame() },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.quizPlayAgain, maxLines = 1)
                            }
                        }
                    }

                    if (roundHistory.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = strings.quizRoundTracks,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                        )

                        LazyColumn(
                            contentPadding = bottomContentPadding,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(
                                items = roundHistory,
                                key = { index, item -> "${index}_${item.track.id}" }
                            ) { _, item ->
                                val liveTrack = allTracks.firstOrNull { it.id == item.track.id } ?: item.track
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .navaGlassCard(shape = RoundedCornerShape(16.dp))
                                        .clickable {
                                            val idx = allTracks.indexOfFirst { it.id == liveTrack.id }.coerceAtLeast(0)
                                            val playList = if (allTracks.isNotEmpty()) allTracks else listOf(liveTrack)
                                            viewModel.playFromList(
                                                tracks = playList,
                                                startIndex = idx,
                                                source = PlaybackSource(PlaybackSourceType.ALL_TRACKS)
                                            )
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TrackArtworkImage(
                                        track = liveTrack,
                                        cornerRadius = 11.dp,
                                        shadowElevation = 0.dp,
                                        iconSize = 18.dp,
                                        decodeSizePx = 120,
                                        modifier = Modifier.size(44.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = bidiSafeText(liveTrack.title),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = bidiSafeText(liveTrack.artist),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = if (item.guessedCorrectly) "✅" else "❌",
                                        fontSize = 15.sp,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                    IconButton(
                                        onClick = { viewModel.toggleFavorite(liveTrack.id) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (liveTrack.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                            contentDescription = null,
                                            tint = if (liveTrack.isFavorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.hideTrack(liveTrack) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.VisibilityOff,
                                            contentDescription = strings.hideTrack,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (burstProgress.value < 0.99f && burstParticles.isNotEmpty()) {
            EmojiParticleOverlay(
                particles = burstParticles,
                progress = burstProgress.value,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun QuizRecordPill(
    label: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black.copy(alpha = 0.24f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(22.dp)
        )
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}

@Composable
private fun SummaryStatColumn(
    label: String,
    value: String,
    color: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold,
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EmojiParticleOverlay(
    particles: List<EmojiParticle>,
    progress: Float,
    modifier: Modifier = Modifier
) {
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
        }
    }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val gravity = 0.85f
        val alphaInt = ((1f - progress).coerceIn(0f, 1f) * 255f).toInt()

        particles.forEach { p ->
            val x = (p.startXFrac + p.vx * progress) * w
            val y = (p.startYFrac + p.vy * progress + 0.5f * gravity * progress * progress) * h
            paint.textSize = p.sizeSp.sp.toPx()
            paint.alpha = alphaInt
            drawContext.canvas.nativeCanvas.drawText(p.emoji, x, y, paint)
        }
    }
}
