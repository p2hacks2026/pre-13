package com.example.myapplication // ← ここは元々書いてあった1行目のままにしてください

// ==========================================
// 機能: 必要なライブラリのインポート
// ==========================================
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.chaquo.python.PyException
import com.google.android.gms.location.LocationServices
import com.google.firebase.crashlytics.buildtools.reloc.org.apache.commons.io.output.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import android.media.AudioAttributes
import android.media.SoundPool

// ==========================================
// 機能: アプリ全体の画面一覧定義
// ==========================================
enum class AppScreen {
    Splash,
    Main,
    Settings,
    Map,
    Result,
    Review
}

data class MatchScreenData(
    val summary: MatchSummary?,
    val targetPhoto: PhotoCardItem,
    val capturedUri: Uri?,
    val errorMessage: String? = null
)

data class MatchedRecord(
    val photoItem: PhotoCardItem,
    val savedPhotoPath: String?
)

// 機能: アプリ全体で使うテーマカラー（マスタード色）
private val BrandGold = Color(0xFFB38600)

// ==========================================
// 機能: アプリの起動エントリーポイント (MainActivity)
// ==========================================
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                HackathonApp()
            }
        }
    }
}

// 撮った写真を一時保存するための FileProvider Uri を作成
private fun createCameraImageUri(context: Context): Uri {
    val imagesDir = File(context.cacheDir, "images").apply { mkdirs() }
    val imageFile = File(imagesDir, "photo_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        imageFile
    )
}

// 合格した写真をアプリ内部ストレージに保存してパスを返す
private fun saveMatchedPhotoToInternalStorage(
    context: Context,
    sourceUri: Uri,
    targetResId: Int
): String? {
    return runCatching {
        val dir = File(context.filesDir, "matched_photos").apply { mkdirs() }
        val destFile = File(dir, "matched_$targetResId.jpg")
        context.contentResolver.openInputStream(sourceUri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output)
            }
        }
        destFile.absolutePath
    }.getOrNull()
}

// SharedPreferences から合格済み resId の集合を読み込む
private fun loadMatchedResIds(prefs: android.content.SharedPreferences): Set<Int> {
    val raw = prefs.getStringSet("matched_res_ids", emptySet()).orEmpty()
    return raw.mapNotNull { it.toIntOrNull() }.toSet()
}

// SharedPreferences に合格済み resId と保存画像パスを保存する
private fun persistMatchedRecord(
    prefs: android.content.SharedPreferences,
    updatedIds: Set<Int>,
    targetResId: Int,
    savedPhotoPath: String?
) {
    prefs.edit()
        .putStringSet("matched_res_ids", updatedIds.map { it.toString() }.toSet())
        .apply {
            if (savedPhotoPath != null) {
                putString("matched_photo_$targetResId", savedPhotoPath)
            }
        }
        .apply()
}

// ==========================================
// 機能: 画面遷移コントローラー (HackathonApp)
// ==========================================
@Composable
fun HackathonApp() {
    var currentScreen by remember { mutableStateOf(AppScreen.Splash) }
    var matchScreenData by remember { mutableStateOf<MatchScreenData?>(null) }
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences("hackathon_prefs", Context.MODE_PRIVATE)
    }

    val photoItems = remember { createPhotoItems() }
    var matchedResIds by remember { mutableStateOf(loadMatchedResIds(prefs)) }

    // PhotoMatcherBridge をバックグラウンドで初期化（画面フリーズ防止）
    var photoMatcherBridge by remember { mutableStateOf<PhotoMatcherBridge?>(null) }
    var bridgeInitError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        launch(Dispatchers.IO) {
            try {
                val bridge = PhotoMatcherBridge(context)
                withContext(Dispatchers.Main) {
                    photoMatcherBridge = bridge
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    bridgeInitError = e.message ?: "初期化エラー"
                }
            }
        }
        delay(2400)
        currentScreen = AppScreen.Main
    }

    val progressPercent = remember(matchedResIds, photoItems) {
        if (photoItems.isEmpty()) 0
        else ((matchedResIds.size * 100f) / photoItems.size).roundToInt().coerceIn(0, 100)
    }

    when (currentScreen) {
        AppScreen.Splash -> SplashScreenView()
        AppScreen.Main -> MainScreenView(
            photoItems = photoItems,
            progressPercent = progressPercent,
            matchedResIds = matchedResIds,
            onOpenSettings = { currentScreen = AppScreen.Settings },
            onOpenMap = { currentScreen = AppScreen.Map },
            onOpenReview = { currentScreen = AppScreen.Review },
            onMatchSuccess = { targetResId, capturedUri ->
                val savedPath = capturedUri?.let {
                    saveMatchedPhotoToInternalStorage(context, it, targetResId)
                }
                val nextIds = matchedResIds + targetResId
                matchedResIds = nextIds
                persistMatchedRecord(prefs, nextIds, targetResId, savedPath)
            },
            onShowResult = { data ->
                matchScreenData = data
                currentScreen = AppScreen.Result
            },
            photoMatcherBridge = photoMatcherBridge,
            bridgeInitError = bridgeInitError
        )
        AppScreen.Settings -> SettingsScreenView(
            onBack = { currentScreen = AppScreen.Main }
        )
        AppScreen.Map -> CurrentLocationMapView(
            onBack = { currentScreen = AppScreen.Main }
        )
        AppScreen.Result -> ResultScreenView(
            data = matchScreenData,
            onBackToMain = { currentScreen = AppScreen.Main }
        )
        AppScreen.Review -> {
            val matchedRecords = remember(matchedResIds, photoItems) {
                photoItems
                    .filter { it.resId in matchedResIds }
                    .map { item ->
                        MatchedRecord(
                            photoItem = item,
                            savedPhotoPath = prefs.getString("matched_photo_${item.resId}", null)
                        )
                    }
            }
            ReviewScreenView(
                records = matchedRecords,
                totalCount = photoItems.size,
                progressPercent = progressPercent,
                onBackToMain = { currentScreen = AppScreen.Main }
            )
        }
    }
}

// 機能: 足跡1歩分のデータ構造
private data class FootprintStep(
    val xRatio: Float,
    val yRatio: Float,
    val rotation: Float,
    val isLeftFoot: Boolean,
    val stepIndex: Int
)

// ==========================================
// 機能: 起動画面 (SplashScreenView)
// ==========================================
@Composable
fun SplashScreenView() {
    val steps = remember {
        listOf(
            FootprintStep(0.62f, 0.08f, -145f, isLeftFoot = false, stepIndex = 0),
            FootprintStep(0.36f, 0.14f, -145f, isLeftFoot = true,  stepIndex = 1),
            FootprintStep(0.37f, 0.25f, -145f, isLeftFoot = false, stepIndex = 2),
            FootprintStep(0.11f, 0.30f, -145f, isLeftFoot = true,  stepIndex = 3),
            FootprintStep(0.45f, 0.86f, 25f,   isLeftFoot = true,  stepIndex = 4),
            FootprintStep(0.67f, 0.78f, 25f,   isLeftFoot = false, stepIndex = 5),
            FootprintStep(0.47f, 0.70f, 25f,   isLeftFoot = true,  stepIndex = 6),
            FootprintStep(0.68f, 0.61f, 25f,   isLeftFoot = false, stepIndex = 7)
        )
    }

    var currentStep by remember { mutableIntStateOf(-1) }

    LaunchedEffect(Unit) {
        for (i in steps.indices) {
            delay(220)
            currentStep = i
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val screenWidth = maxWidth
        val screenHeight = maxHeight

        steps.forEach { step ->
            val visible = currentStep >= step.stepIndex
            val alpha by animateFloatAsState(
                targetValue = if (visible) 1f else 0f,
                animationSpec = tween(durationMillis = 240),
                label = "footprintAlpha"
            )

            FootprintImage(
                isLeftFoot = step.isLeftFoot,
                footprintSize = 60.dp,
                modifier = Modifier
                    .offset(
                        x = screenWidth * step.xRatio,
                        y = screenHeight * step.yRatio
                    )
                    .rotate(step.rotation)
                    .alpha(alpha)
            )
        }

        Image(
            painter = painterResource(id = R.drawable.splash_logo),
            contentDescription = "アプリロゴ",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .align(Alignment.Center)
                .size(160.dp)
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 36.dp, bottom = 56.dp)
        ) {
            Text(
                text = "Made by",
                color = Color.White,
                fontSize = 13.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Image(
                painter = painterResource(id = R.drawable.fit),
                contentDescription = "FIT ロゴ",
                contentScale = ContentScale.Fit,
                modifier = Modifier.height(60.dp)
            )
        }
    }
}

@Composable
private fun FootprintImage(
    isLeftFoot: Boolean,
    footprintSize: Dp,
    modifier: Modifier = Modifier
) {
    val resId = if (isLeftFoot) {
        R.drawable.footprint_left
    } else {
        R.drawable.footprint_right
    }

    Image(
        painter = painterResource(id = resId),
        contentDescription = if (isLeftFoot) "左足の足跡" else "右足の足跡",
        contentScale = ContentScale.Fit,
        modifier = modifier.size(footprintSize)
    )
}

// ==========================================
// 機能: カルーセル表示用の写真＆文言データ構造
// ==========================================
data class PhotoCardItem(
    val resId: Int,
    val title: String,
    val caption: String,
    val bottomNote: String,
    val noteIconResId: Int = R.drawable.what
)

private fun createPhotoItems(): List<PhotoCardItem> = listOf(
    PhotoCardItem(R.drawable.art, "静かに佇む絵画", "この絵を知るものは意外と少ないらしい", "これは比較的簡単かも！", noteIconResId = R.drawable.image0),
    PhotoCardItem(R.drawable.bikebox, "バイクボックスを訪ねて", "役目はこれからか、それとも用済みか", "何気なく見てるかもしれないね！", noteIconResId = R.drawable.whathappy),
    PhotoCardItem(R.drawable.circle, "丸い会議室", "机は丸いが、会議も丸くしたいものだ", "会議中はあまり入っちゃダメそうだね", noteIconResId = R.drawable.sad),
    PhotoCardItem(R.drawable.firehydrant, "謎の消火栓", "上の黒き物体は何のため", "上の黒いのものすごく気になるけど…", noteIconResId = R.drawable.whatwhat),
    PhotoCardItem(R.drawable.origami, "部屋の前の折り紙", "誰かが小さな彩りを添えたようだ", "あまり有名な場所ではないみたい。\n難しいね。", noteIconResId = R.drawable.image0),
    PhotoCardItem(R.drawable.outside, "屋外の風景", "岩が邪魔に見えるのだが…果たして", "場所の特定は簡単そうだけど、厳密に割り出せるかな？", noteIconResId = R.drawable.happy),
    PhotoCardItem(R.drawable.sculpture, "白き石膏像", "彼は今も動きと止め続けている", "この場所といえば…？\nズバリ？", noteIconResId = R.drawable.whathappy),
    PhotoCardItem(R.drawable.stairs, "剥き出しの階段群", "デザインを突き詰めた先に", "どこの階段なんだろう、\nどこの画角なんだろう？", noteIconResId = R.drawable.whathappy),
    PhotoCardItem(R.drawable.unkonw, "？？？", "盛者必衰は未来大でも健在か", "今は使われてないのかな？\n少なくとも人通りは少ないみたい", noteIconResId = R.drawable.dontknow)
)

// ==========================================
// 機能: メイン画面 (MainScreenView)
// ==========================================
@SuppressLint("CoroutineCreationDuringComposition", "UseKtx")
@Composable
fun MainScreenView(
    photoItems: List<PhotoCardItem>,
    progressPercent: Int,
    matchedResIds: Set<Int>,
    onOpenMap: () -> Unit,
    onOpenReview: () -> Unit,
    onMatchSuccess: (Int, Uri?) -> Unit,
    onShowResult: (MatchScreenData) -> Unit,
    photoMatcherBridge: PhotoMatcherBridge?,
    bridgeInitError: String?,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val noteTapCounts = remember { mutableStateMapOf<Int, Int>() }
    val unlockedSecretNoteIds = remember { mutableStateListOf<Int>() }

    var previewPhoto by remember { mutableStateOf<PhotoCardItem?>(null) }
    val prefs = remember {
        context.getSharedPreferences("hackathon_prefs", Context.MODE_PRIVATE)
    }
    val locationPermissions = remember {
        arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
    }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            onOpenMap()
        }
    }

    val registeredReferenceIds = remember { mutableSetOf<String>() }
    var isProcessing by remember { mutableStateOf(false) }

    val thumbnailCache = remember { mutableStateMapOf<Int, ImageBitmap>() }
    LaunchedEffect(photoItems) {
        withContext(Dispatchers.IO) {
            photoItems.forEach { item ->
                if (item.resId !in thumbnailCache) {
                    val bitmap = decodeResizedBitmap(
                        context = context,
                        resId = item.resId,
                        maxWidth = 600,
                        maxHeight = 450
                    )
                    if (bitmap != null) {
                        val imageBitmap = bitmap.asImageBitmap()
                        withContext(Dispatchers.Main) {
                            thumbnailCache[item.resId] = imageBitmap
                        }
                    }
                }
            }
        }
    }

    // 効果音（SoundPool）の準備と画面終了時の解放
    val soundPool = remember {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        SoundPool.Builder()
            .setMaxStreams(2)
            .setAudioAttributes(attributes)
            .build()
    }
    val secretSoundId = remember {
        soundPool.load(context, R.raw.dead, 1)
    }
    DisposableEffect(Unit) {
        onDispose {
            soundPool.release()
        }
    }

    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { photoItems.size }
    )

    val currentPhoto by remember(photoItems) {
        derivedStateOf {
            photoItems[pagerState.settledPage.coerceIn(0, photoItems.lastIndex)]
        }
    }

    val latestBridge by rememberUpdatedState(photoMatcherBridge)
    val latestBridgeInitError by rememberUpdatedState(bridgeInitError)

    var pendingCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingTargetResId by rememberSaveable { mutableStateOf<Int?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val uriString = pendingCameraUriString
        val targetResId = pendingTargetResId ?: currentPhoto.resId
        val targetItem = photoItems.firstOrNull { it.resId == targetResId } ?: currentPhoto
        pendingCameraUriString = null
        pendingTargetResId = null

        val uri = uriString?.toUri()
        if (!success || uri == null) {
            statusMessage = "写真撮影がキャンセルされました"
            return@rememberLauncherForActivityResult
        }

        isProcessing = true
        statusMessage = "画像を比較中..."

        scope.launch(Dispatchers.IO) {
            try {
                var waitedMs = 0L
                while (latestBridge == null && latestBridgeInitError == null && waitedMs < 15_000L) {
                    delay(200)
                    waitedMs += 200
                }

                val bridge = latestBridge
                if (bridge == null) {
                    val err = latestBridgeInitError ?: "画像エンジンの初期化がタイムアウトしました"
                    withContext(Dispatchers.Main) {
                        statusMessage = "初期化エラー: $err"
                        Toast.makeText(context, statusMessage, Toast.LENGTH_LONG).show()
                        onShowResult(
                            MatchScreenData(
                                summary = null,
                                targetPhoto = targetItem,
                                capturedUri = uri,
                                errorMessage = err
                            )
                        )
                    }
                    return@launch
                }

                val referenceId = context.resources.getResourceEntryName(targetResId)
                if (referenceId !in registeredReferenceIds) {
                    val referenceUri = "android.resource://${context.packageName}/$targetResId".toUri()
                    bridge.registerReferenceByUri(
                        referenceId = referenceId,
                        imageUri = referenceUri,
                        context = context
                    )
                    withContext(Dispatchers.Main) {
                        registeredReferenceIds.add(referenceId)
                    }
                }

                val summary = bridge.compareSingleImage(
                    referenceId = referenceId,
                    candidateUri = uri,
                    context = context
                )
                withContext(Dispatchers.Main) {
                    if (summary?.status == "MATCH") {
                        onMatchSuccess(targetItem.resId, uri)
                    }
                    statusMessage = "比較完了: ${summary?.status ?: "結果なし"}"
                    onShowResult(
                        MatchScreenData(
                            summary = summary,
                            targetPhoto = targetItem,
                            capturedUri = uri
                        )
                    )
                }
            } catch (e: PyException) {
                withContext(Dispatchers.Main) {
                    val err = "比較エラー: ${e.message}"
                    statusMessage = err
                    onShowResult(
                        MatchScreenData(
                            summary = null,
                            targetPhoto = targetItem,
                            capturedUri = uri,
                            errorMessage = err
                        )
                    )
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    val err = "画像処理エラー: ${e.message}"
                    statusMessage = err
                    onShowResult(
                        MatchScreenData(
                            summary = null,
                            targetPhoto = targetItem,
                            capturedUri = uri,
                            errorMessage = err
                        )
                    )
                }
            } finally {
                withContext(Dispatchers.Main) {
                    isProcessing = false
                }
            }
        }
    }

    val launchCamera = {
        try {
            val uri = createCameraImageUri(context)
            pendingCameraUriString = uri.toString()
            pendingTargetResId = currentPhoto.resId
            takePictureLauncher.launch(uri)
        } catch (e: Exception) {
            statusMessage = "カメラ起動エラー: ${e.message}"
            Toast.makeText(context, statusMessage, Toast.LENGTH_LONG).show()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted: Boolean ->
        if (granted) {
            launchCamera()
        } else {
            statusMessage = "カメラ権限が許可されていません（設定から許可してください）"
            Toast.makeText(context, statusMessage, Toast.LENGTH_LONG).show()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .navigationBarsPadding()
    ) {
        GearIconButton(
            onClick = onOpenSettings,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 24.dp, end = 20.dp)
                .size(44.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 56.dp, bottom = 128.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            ProgressRingCard(
                percent = progressPercent,
                modifier = Modifier.size(220.dp)
            )

            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 2,
                key = { page -> photoItems[page].resId },
                contentPadding = PaddingValues(horizontal = 56.dp),
                pageSpacing = 18.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
            ) { page ->
                val item = photoItems[page]
                val cachedImage = thumbnailCache[item.resId]
                val isCleared = item.resId in matchedResIds

                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF3F3F3)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable {
                            previewPhoto = item
                        }
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (cachedImage != null) {
                            Image(
                                bitmap = cachedImage,
                                contentDescription = "${item.title}：${item.caption}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xFFEAEAEA)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = BrandGold,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        if (isCleared) {
                            Surface(
                                color = Color(0xFF2E7D32),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = "合格済み",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.55f))
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = item.title,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = item.caption,
                                color = Color.White.copy(alpha = 0.9f),
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // 機能: 25回タップで画像変更
            val currentTapCount = noteTapCounts[currentPhoto.resId] ?: 0
            val isSecretUnlocked = currentPhoto.resId in unlockedSecretNoteIds
            val activeIconResId = if (isSecretUnlocked) {
                R.drawable.karaage
            } else {
                currentPhoto.noteIconResId
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 24.dp)
            ) {
                Image(
                    painter = painterResource(id = activeIconResId),
                    contentDescription = "ヒントアイコン",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(150.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val nextCount = (noteTapCounts[currentPhoto.resId] ?: 0) + 1
                            noteTapCounts[currentPhoto.resId] = nextCount
                            if (nextCount >= 25 && currentPhoto.resId !in unlockedSecretNoteIds) {
                                unlockedSecretNoteIds.add(currentPhoto.resId)
                                soundPool.play(secretSoundId, 1f, 1f, 1, 0, 1f)
                                Toast.makeText(context, "25回タップ達成！", Toast.LENGTH_SHORT).show()
                            }
                        }
                )
                Text(
                    text = currentPhoto.bottomNote,
                    color = Color.Black,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Start
                )
            }
        }

        BottomActionBar(
            onReviewClick = onOpenReview,
            onFindClick = {
                when {
                    isProcessing -> {
                        Toast.makeText(context, "画像を比較中です。少しお待ちください。", Toast.LENGTH_SHORT).show()
                    }
                    else -> {
                        val hasCameraPermission = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED

                        if (hasCameraPermission) {
                            launchCamera()
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    }
                }
            },
            onSearchClick = {
                val alreadyPrompted = prefs.getBoolean("location_prompted_once", false)
                when {
                    hasLocationPermission(context) -> {
                        onOpenMap()
                    }
                    !alreadyPrompted -> {
                        prefs.edit().putBoolean("location_prompted_once", true).apply()
                        locationPermissionLauncher.launch(locationPermissions)
                    }
                    else -> {
                        openAppSettings(context)
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
        )

        previewPhoto?.let { photo ->
            key(photo.resId) {
                PhotoPreviewDialog(
                    photo = photo,
                    onDismiss = { previewPhoto = null }
                )
            }
        }
    }
}

// ==========================================
// 機能: ふりかえる画面 (ReviewScreenView)
// ==========================================
@Composable
fun ReviewScreenView(
    records: List<MatchedRecord>,
    totalCount: Int,
    progressPercent: Int,
    onBackToMain: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .navigationBarsPadding()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "ふりかえる",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "合格済み: ${records.size} / $totalCount 枚（進捗率 $progressPercent%）",
            color = Color.DarkGray,
            fontSize = 14.sp
        )

        if (records.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "まだ合格した写真はありません。\n「みつける」から撮影して合格を目指そう！",
                    color = Color.Gray,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(records, key = { it.photoItem.resId }) { record ->
                    val capturedBitmap = remember(record.savedPhotoPath) {
                        record.savedPhotoPath?.let { path ->
                            runCatching {
                                File(path).takeIf { it.exists() }?.let { file ->
                                    BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                                }
                            }.getOrNull()
                        }
                    }

                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFF7F7F7)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = record.photoItem.title,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(130.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = record.photoItem.resId),
                                    contentDescription = "お手本写真",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                if (capturedBitmap != null) {
                                    Image(
                                        bitmap = capturedBitmap,
                                        contentDescription = "合格した撮影写真",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                } else {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFFE5E5E5))
                                    ) {
                                        Text("撮影画像なし", color = Color.DarkGray, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Button(
            onClick = onBackToMain,
            colors = ButtonDefaults.buttonColors(
                containerColor = BrandGold,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text("メイン画面に戻る", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ==========================================
// 機能: 判定結果画面 (ResultScreenView)
// ==========================================
@Composable
fun ResultScreenView(
    data: MatchScreenData?,
    onBackToMain: () -> Unit
) {
    val context = LocalContext.current
    val summary = data?.summary
    val status = summary?.status

    val (resultTitle, badgeColor) = when {
        data?.errorMessage != null -> "判定エラー" to Color(0xFFC62828)
        status == "MATCH" -> "合ってる！" to Color(0xFF2E7D32)
        status == "SAME_PLACE_DIFFERENT_COMPOSITION" -> "場所は近いけど構図が違う" to BrandGold
        status == "NOT_MATCH" -> "合ってない…" to Color(0xFFC62828)
        else -> "判定データ不足" to Color.Gray
    }

    val capturedBitmap = remember(data?.capturedUri) {
        data?.capturedUri?.let { uri ->
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .navigationBarsPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            Surface(
                color = badgeColor,
                shape = RoundedCornerShape(999.dp)
            ) {
                Text(
                    text = resultTitle,
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "お題: ${data?.targetPhoto?.title ?: "不明"}",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Black
            )

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
            ) {
                if (data?.targetPhoto != null) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        Image(
                            painter = painterResource(id = data.targetPhoto.resId),
                            contentDescription = "お手本写真",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Card(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    if (capturedBitmap != null) {
                        Image(
                            bitmap = capturedBitmap,
                            contentDescription = "撮影した写真",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFFF0F0F0))
                        ) {
                            Text("撮影画像なし", color = Color.DarkGray)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            if (data?.errorMessage != null) {
                Text(
                    text = data.errorMessage,
                    color = Color(0xFFC62828),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
            } else if (summary != null) {
                Text("判定ステータス: ${summary.status}", fontSize = 14.sp)
                Text(
                    text = "総合スコア: ${summary.finalScore?.let { "%.3f".format(it) } ?: "-"}",
                    fontSize = 14.sp
                )
                Text(
                    text = "場所スコア: ${summary.placeScore?.let { "%.3f".format(it) } ?: "-"} / 構図スコア: ${summary.compositionScore?.let { "%.3f".format(it) } ?: "-"}",
                    fontSize = 13.sp,
                    color = Color.DarkGray
                )
            }
        }

        Button(
            onClick = onBackToMain,
            colors = ButtonDefaults.buttonColors(
                containerColor = BrandGold,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text("メイン画面に戻る", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private fun decodeResizedBitmap(
    context: Context,
    resId: Int,
    maxWidth: Int = 800,
    maxHeight: Int = 600
): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeResource(context.resources, resId, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    while ((bounds.outHeight / sampleSize) > maxHeight || (bounds.outWidth / sampleSize) > maxWidth) {
        sampleSize *= 2
    }

    val options = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.RGB_565
    }
    return BitmapFactory.decodeResource(context.resources, resId, options)
}

@Composable
private fun PhotoPreviewDialog(
    photo: PhotoCardItem,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.92f))
                .clickable(onClick = onDismiss)
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = false, onClick = {})
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(16.dp))
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 4f)
                                scale = newScale
                                offset = if (newScale > 1f) {
                                    offset + pan
                                } else {
                                    Offset.Zero
                                }
                            }
                        }
                ) {
                    Image(
                        painter = painterResource(id = photo.resId),
                        contentDescription = "${photo.title}：${photo.caption}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            )
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = photo.title,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = photo.caption,
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (scale > 1f) {
                        OutlinedButton(
                            onClick = {
                                scale = 1f
                                offset = Offset.Zero
                            }
                        ) {
                            Text("等倍に戻す", color = Color.White)
                        }
                    }
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BrandGold,
                            contentColor = Color.White
                        )
                    ) {
                        Text("閉じる")
                    }
                }
            }
        }
    }
}

@Composable
fun CurrentLocationMapView(onBack: () -> Unit) {
    val context = LocalContext.current
    var currentGeoPoint by remember { mutableStateOf(GeoPoint(41.7738, 140.7264)) }
    var statusLabel by remember { mutableStateOf("現在地を取得中...") }

    LaunchedEffect(Unit) {
        Configuration.getInstance().apply {
            userAgentValue = "P2HacksApp/1.0 (com.example.myapplication)"
            osmdroidBasePath = context.cacheDir.resolve("osmdroid")
            osmdroidTileCache = context.cacheDir.resolve("osmdroid/tiles")
        }

        if (hasLocationPermission(context)) {
            val fusedClient = LocationServices.getFusedLocationProviderClient(context)
            try {
                fusedClient.lastLocation
                    .addOnSuccessListener { location ->
                        if (location != null) {
                            currentGeoPoint = GeoPoint(location.latitude, location.longitude)
                            statusLabel = "現在地を表示中 (${"%.4f".format(location.latitude)}, ${"%.4f".format(location.longitude)})"
                        } else {
                            statusLabel = "位置情報が未取得のため初期位置を表示中"
                        }
                    }
                    .addOnFailureListener {
                        statusLabel = "現在地の取得に失敗したため初期位置を表示中"
                    }
            } catch (_: SecurityException) {
                statusLabel = "位置情報権限がありません"
            }
        } else {
            statusLabel = "位置情報権限が許可されていません"
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                Configuration.getInstance().apply {
                    userAgentValue = "P2HacksApp/1.0 (com.example.myapplication)"
                    osmdroidBasePath = ctx.cacheDir.resolve("osmdroid")
                    osmdroidTileCache = ctx.cacheDir.resolve("osmdroid/tiles")
                }
                MapView(ctx).apply {
                    setTileSource(TileSourceFactory.MAPNIK)
                    setMultiTouchControls(true)
                    controller.setZoom(15.0)
                    controller.setCenter(currentGeoPoint)
                }
            },
            update = { mapView ->
                mapView.controller.animateTo(currentGeoPoint)
                mapView.overlays.clear()
                val marker = Marker(mapView).apply {
                    position = currentGeoPoint
                    title = "現在地"
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                }
                mapView.overlays.add(marker)
                mapView.invalidate()
            }
        )

        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(16.dp),
            tonalElevation = 4.dp,
            shape = MaterialTheme.shapes.medium
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(onClick = onBack) {
                    Text("戻る")
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ProgressRingCard(
    percent: Int,
    modifier: Modifier = Modifier
) {
    val clamped = percent.coerceIn(0, 100)
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 22.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            val topLeft = Offset(inset, inset)

            drawArc(
                color = BrandGold.copy(alpha = 0.18f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )

            drawArc(
                color = BrandGold,
                startAngle = -90f,
                sweepAngle = 360f * (clamped / 100f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "進捗率",
                color = Color.Black,
                fontSize = 24.sp,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "$clamped%",
                color = Color.Black,
                fontSize = 42.sp,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun BottomActionBar(
    onReviewClick: () -> Unit,
    onFindClick: () -> Unit,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.height(124.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .align(Alignment.Center)
                .offset(y = (-10).dp)
                .background(BrandGold)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .offset(y = 10.dp)
                    .padding(bottom = 0.dp, start = 20.dp, end = 4.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(onClick = onReviewClick)
                    .padding(4.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.shelf),
                    contentDescription = "ふりかえるアイコン",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(45.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "ふりかえる",
                    color = Color.Black,
                    fontSize = 16.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .offset(x = (-24).dp)
                    .size(116.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(width = 7.dp, color = BrandGold, shape = CircleShape)
                    .clickable(onClick = onFindClick)
                    .padding(8.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.camera),
                    contentDescription = "みつけるカメラアイコン",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "みつける",
                    color = Color.Black,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .offset(x = (-20).dp, y = 18.dp)
                    .padding(bottom = 8.dp, start = 4.dp, end = 4.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(onClick = onSearchClick)
                    .padding(4.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.map),
                    contentDescription = "さがすアイコン",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(45.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "さがす",
                    color = Color.Black,
                    fontSize = 16.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
    }
    context.startActivity(intent)
}

private fun hasLocationPermission(context: Context): Boolean {
    return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
}

@Composable
private fun GearIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(34.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val outerR = size.minDimension * 0.44f
            val innerR = size.minDimension * 0.25f
            val holeR = size.minDimension * 0.11f
            val teeth = 8

            for (i in 0 until teeth) {
                val angleRad = (i * (360.0 / teeth)) * PI / 180.0
                val toothCenter = Offset(
                    x = cx + (outerR * 0.92f * cos(angleRad)).toFloat(),
                    y = cy + (outerR * 0.92f * sin(angleRad)).toFloat()
                )
                drawCircle(
                    color = BrandGold,
                    radius = size.minDimension * 0.11f,
                    center = toothCenter
                )
            }

            drawCircle(
                color = BrandGold,
                radius = innerR + (outerR - innerR) * 0.5f,
                center = Offset(cx, cy),
                style = Stroke(width = (outerR - innerR) * 0.95f)
            )

            drawCircle(
                color = Color.White,
                radius = holeR,
                center = Offset(cx, cy)
            )
        }
    }
}

@Composable
fun SettingsScreenView(onBack: () -> Unit) {
    var autoUpload by remember { mutableStateOf(true) }
    var shareLocation by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("設定画面", style = MaterialTheme.typography.headlineMedium)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("写真アップロードを有効にする")
            Switch(checked = autoUpload, onCheckedChange = { autoUpload = it })
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("位置情報を利用する")
            Switch(checked = shareLocation, onCheckedChange = { shareLocation = it })
        }

        Spacer(modifier = Modifier.weight(1f))

        OutlinedButton(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("メイン画面に戻る")
        }
    }
}

fun Bitmap.toByteArray(
    format: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG,
    quality: Int = 100
): ByteArray {
    return ByteArrayOutputStream().use { stream ->
        this.compress(format, quality, stream)
        stream.toByteArray()
    }
}