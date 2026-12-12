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
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
//import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.delay
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.chaquo.python.PyException
import com.google.firebase.crashlytics.buildtools.reloc.org.apache.commons.io.output.ByteArrayOutputStream
import androidx.core.net.toUri
import androidx.compose.ui.graphics.ImageBitmap
import android.widget.Toast
import androidx.compose.runtime.saveable.rememberSaveable


// ==========================================
// 機能: アプリ全体の画面一覧定義
// ==========================================
enum class AppScreen {
    Splash,
    Main,
    Settings,
    Map
}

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

// ==========================================
// 機能: 画面遷移コントローラー (HackathonApp)
// ==========================================
@Composable
fun HackathonApp() {
    var currentScreen by remember { mutableStateOf(AppScreen.Splash) }
    val context = LocalContext.current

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

    when (currentScreen) {
        AppScreen.Splash -> SplashScreenView()
        AppScreen.Main -> MainScreenView(
            onOpenSettings = { currentScreen = AppScreen.Settings },
            onOpenMap = { currentScreen = AppScreen.Map },
            photoMatcherBridge = photoMatcherBridge,
            bridgeInitError = bridgeInitError
        )
        AppScreen.Settings -> SettingsScreenView(
            onBack = { currentScreen = AppScreen.Main }
        )
        AppScreen.Map -> CurrentLocationMapView(
            onBack = {
                currentScreen = AppScreen.Main
            }
        )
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

        Text(
            text = "ロゴ",
            color = Color.White,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.Center)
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
private data class PhotoCardItem(
    val resId: Int,
    val title: String,
    val caption: String,
    val bottomNote: String
)

// ==========================================
// 機能: メイン画面 (MainScreenView)
// ==========================================
@SuppressLint("CoroutineCreationDuringComposition", "UseKtx")
@Composable
fun MainScreenView(
        onOpenMap: () -> Unit,
        photoMatcherBridge: PhotoMatcherBridge?,
        bridgeInitError: String?,
        onOpenSettings: () -> Unit
    ) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // タップして拡大プレビュー中の写真（null なら非表示）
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

    var progressPercent by remember { mutableIntStateOf(100) }
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    val registeredReferenceIds = remember { mutableSetOf<String>() }
    var isProcessing by remember { mutableStateOf(false) }

    // ② 候補画像（比較したい写真）の選択ランチャー
/*    val candidatePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) {
            "候補画像の選択がキャンセルされました"
            return@rememberLauncherForActivityResult
        }
        candidateUri = uri

        if (referenceUri == null) {
            "先に「① 基準画像を選ぶ」からお手本写真を登録してください。"
            return@rememberLauncherForActivityResult
        }

        val bridge = photoMatcherBridge // Variable is same as 'photoMatcherBridge' and can be inlined
        if (bridge == null) {
            "画像エンジン準備中です。少し待ってから再度お試しください。"
            return@rememberLauncherForActivityResult
        }

        var isProcessing: Boolean = true
        "画像を比較中..."
        scope.launch(Dispatchers.IO) {
            try {
                val summary = bridge.compareSingleImage(
                    referenceId = referenceId,
                    candidateUri = uri,
                    context = context
                )
                withContext(Dispatchers.Main) {
                    matchResult = summary
                    "比較完了: ${summary?.status ?: "結果なし"}"
                }
            } catch (e: PyException) {
                withContext(Dispatchers.Main) {
                    "比較エラー: ${e.message}"
                }
            } finally {
                withContext(Dispatchers.Main) {
                    isProcessing = false
                }
            }
        }
    }*/

    val photoItems = remember {
        listOf(
            PhotoCardItem(R.drawable.art, "静かに佇む絵画", "この絵を知るものは意外と少ないらしい","これは比較的簡単かも！"),
            PhotoCardItem(R.drawable.bikebox, "バイクボックスを訪ねて", "役目はこれからか、それとも用済みか","何気なく見てるかもしれないね！"),
            PhotoCardItem(R.drawable.circle, "丸い会議室", "机は丸いが、会議も丸くしたいものだ","会議中はあまり入っちゃダメそうだね"),
            PhotoCardItem(R.drawable.firehydrant, "謎の消火栓", "上の黒き物体は何のため","上の黒いのものすごく気になるけど…"),
            PhotoCardItem(R.drawable.origami, "部屋の前の折り紙", "誰かが小さな彩りを添えたようだ","あまり有名な場所ではないみたい。\n難しいね。"),
            PhotoCardItem(R.drawable.outside, "屋外の風景", "岩が邪魔に見えるのだが…果たして","場所の特定は簡単そうだけど、厳密に割り出せるかな？"),
            PhotoCardItem(R.drawable.sculpture, "白き石膏像", "彼は今も動きと止め続けている","この場所といえば…？\nズバリ？"),
            PhotoCardItem(R.drawable.stairs, "剥き出しの階段群", "デザインを突き詰めた先に","どこの階段なんだろう、\nどこの画角なんだろう？"),
            PhotoCardItem(R.drawable.unkonw, "？？？", "盛者必衰は未来大でも健在か","今は使われてないのかな？\n少なくとも人通りは少ないみたい")
        )
    }
    // 全カードの縮小済み ImageBitmap を保持するキャッシュ（再デコードを防止）
    val thumbnailCache = remember { mutableStateMapOf<Int, ImageBitmap>() }
    // バックグラウンドで一度だけ縮小デコードしてキャッシュに格納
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

    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { photoItems.size }
    )

    val currentPhoto by remember(photoItems) {
        derivedStateOf {
            photoItems[pagerState.settledPage.coerceIn(0, photoItems.lastIndex)]
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedImageUri = uri
        }
    }

    // 撮影完了後に実行する処理を保持
    var onPhotoCaptured by remember { mutableStateOf<((Uri) -> Unit)?>(null) }

    // ここから

    // 最新の Bridge 状態とエラーをカメラ復帰後にも参照できるようにする
    val latestBridge by rememberUpdatedState(photoMatcherBridge)
    val latestBridgeInitError by rememberUpdatedState(bridgeInitError)

    // 撮影中の一時保存 Uri と対象写真の resId（カメラ遷移中に Activity が再生成されても消えないよう rememberSaveable を使用）
    var pendingCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingTargetResId by rememberSaveable { mutableStateOf<Int?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    // 機能: 標準カメラアプリを起動してフル解像度の写真を保存するランチャー
    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val uriString = pendingCameraUriString
        val targetResId = pendingTargetResId ?: currentPhoto.resId
        pendingCameraUriString = null
        pendingTargetResId = null

        val uri = uriString?.toUri()
        if (!success || uri == null) {
            statusMessage = "写真撮影がキャンセルされました"
            println(statusMessage)
            return@rememberLauncherForActivityResult
        }

        selectedImageUri = uri
        isProcessing = true
        statusMessage = "画像を比較中..."
        println("撮影完了: $uri")

        scope.launch(Dispatchers.IO) {
            try {
                // Python エンジンがまだ初期化中であれば最大 15 秒待機する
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
                    }
                    return@launch
                }

                // 1. カルーセル選択中の画像を Uri 化して基準画像として登録（未登録時のみ）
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

                // 2. 撮影した画像の Uri を比較画像として登録・判定
                val summary = bridge.compareSingleImage(
                    referenceId = referenceId,
                    candidateUri = uri,
                    context = context
                )
                withContext(Dispatchers.Main) {
                    statusMessage = "比較完了: ${summary?.status ?: "結果なし"}"
                    println(statusMessage)
                    Toast.makeText(context, statusMessage, Toast.LENGTH_SHORT).show()
                }
            } catch (e: PyException) {
                withContext(Dispatchers.Main) {
                    statusMessage = "比較エラー: ${e.message}"
                    println(statusMessage)
                    Toast.makeText(context, statusMessage, Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    statusMessage = "画像処理エラー: ${e.message}"
                    println(statusMessage)
                    Toast.makeText(context, statusMessage, Toast.LENGTH_LONG).show()
                }
            } finally {
                withContext(Dispatchers.Main) {
                    isProcessing = false
                }
            }
        }
    }

    // カメラ起動用の共通処理
    val launchCamera = {
        try {
            val uri = createCameraImageUri(context)
            pendingCameraUriString = uri.toString()
            pendingTargetResId = currentPhoto.resId
            takePictureLauncher.launch(uri)
        } catch (e: Exception) {
            statusMessage = "カメラ起動エラー: ${e.message}"
            println(statusMessage)
            Toast.makeText(context, statusMessage, Toast.LENGTH_LONG).show()
        }
    }

    // 機能: カメラ権限リクエストランチャー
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


    // ここまで

    // 撮影中の一時保存 Uri を保持
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

/*    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val uri = pendingCameraUri
        pendingCameraUri = null

        if (success && uri != null) {
            selectedImageUri = uri
            onPhotoCaptured?.invoke(uri)
        } else {
            println("写真撮影がキャンセルされました")
            println(bridgeInitError)
        }
        onPhotoCaptured = null
    }*/

    val permissionsToRequest = remember {
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_IMAGES)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }.toTypedArray()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> }

/*    // 機能: 標準カメラアプリを起動してフル解像度の写真を保存するランチャー
    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            selectedImageUri = uri
            // 必要に応じてここで進捗率を増やすなどの処理を追加可能
        }
        pendingCameraUri = null
    }*/

    // カメラ起動用の共通処理
/*    val launchCamera = {
        val uri = createCameraImageUri(context)
        pendingCameraUri = uri
        takePictureLauncher.launch(uri)
    }*/

    // 機能: カメラ権限リクエストランチャー
    /*val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted: Boolean ->
        if (granted) {
            launchCamera()
        }
    }*/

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

            // 機能: 横スクロール写真カルーセル（表示用に画素数を落として読み込み）
            // 基準画像（お手本）を選択する箇所
            // 機能: 横スクロール写真カルーセル（キャッシュ済みの ImageBitmap のみを描画）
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
                            // 非同期読み込み完了までの軽量プレースホルダー（元画像は読み込まない）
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

            // 機能: カルーセル下に選択中写真用の別文言を表示
            Text(
                text = currentPhoto.bottomNote,
                color = Color.Black,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        }

        BottomActionBar(
            onReviewClick = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onFindClick = {
                when {
                    isProcessing -> {
                        Toast.makeText(context, "画像を比較中です。少しお待ちください。", Toast.LENGTH_SHORT).show()
                    }
                    else -> {
                        // 「みつける」押下時: カメラ権限を確認してカメラを起動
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
    }
}

// 元ファイルはそのままに、800x600 以内に収まるよう画素数を間引いて読み込む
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
        inPreferredConfig = Bitmap.Config.RGB_565 // メモリ使用量とGPU転送負荷が約半分になるらしい
    }
    return BitmapFactory.decodeResource(context.resources, resId, options)
}

// ==========================================
// 機能: 元解像度プレビューダイアログ (PhotoPreviewDialog)
// - 縮小なしの painterResource で元画像を表示
// - 閉じるボタンまたは背景タップで閉じる
// ==========================================
// ==========================================
// 機能: 元解像度プレビューダイアログ (PhotoPreviewDialog)
// - 縮小なしの painterResource で元画像を表示
// - ピンチズーム＆ドラッグ移動に対応
// - 閉じるボタンまたは背景タップで閉じる
// ==========================================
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
        launch(Dispatchers.IO) {
/*            try {
                val bridge = PhotoMatcherBridge(context)
                withContext(Dispatchers.Main) {
                    photoMatcherBridge = bridge
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    bridgeInitError = e.message ?: "初期化エラー"
                }
            }*/
        }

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