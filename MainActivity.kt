package com.example.myapplication // ← ここは元々書いてあった1行目のままにしてください

import android.Manifest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

enum class AppScreen {
    Splash,
    Main,
    Settings
}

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

@Composable
fun HackathonApp() {
    var currentScreen by remember { mutableStateOf(AppScreen.Splash) }

    // 足跡8歩分のアニメーション後にメイン画面へ遷移
    LaunchedEffect(Unit) {
        delay(2400)
        currentScreen = AppScreen.Main
    }

    when (currentScreen) {
        AppScreen.Splash -> SplashScreenView()
        AppScreen.Main -> MainScreenView(
            onOpenSettings = { currentScreen = AppScreen.Settings }
        )
        AppScreen.Settings -> SettingsScreenView(
            onBack = { currentScreen = AppScreen.Main }
        )
    }
}

private data class FootprintStep(
    val xRatio: Float,   // 画面横幅に対する割合 (0.0〜1.0)
    val yRatio: Float,   // 画面高さに対する割合 (0.0〜1.0)
    val rotation: Float, // 角度
    val stepIndex: Int   // 表示される順番
)

@Composable
fun SplashScreenView() {
    // 画面比率ベースなので機種サイズが変わっても配置が崩れにくい
    val steps = remember {
        listOf(
            // 上側グループ（右上 → 左下へてくてく）
            FootprintStep(0.62f, 0.08f, -145f, 0),
            FootprintStep(0.36f, 0.14f, -145f, 1),
            FootprintStep(0.37f, 0.25f, -145f, 2),
            FootprintStep(0.11f, 0.30f, -145f, 3),
            // 下側グループ（右下 → 中央へてくてく）
            FootprintStep(0.45f, 0.86f, 25f, 4),
            FootprintStep(0.67f, 0.78f, 25f, 5),
            FootprintStep(0.47f, 0.70f, 25f, 6),
            FootprintStep(0.68f, 0.61f, 25f, 7)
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

        // 1. てくてく足跡
        steps.forEach { step ->
            val visible = currentStep >= step.stepIndex
            val alpha by animateFloatAsState(
                targetValue = if (visible) 1f else 0f,
                animationSpec = tween(durationMillis = 240),
                label = "footprintAlpha"
            )

            FootprintGraphic(
                modifier = Modifier
                    .offset(
                        x = screenWidth * step.xRatio,
                        y = screenHeight * step.yRatio
                    )
                    .rotate(step.rotation)
                    .alpha(alpha)
            )
        }

        // 2. 中央ロゴ（画像を用意したら Image(painter = painterResource(R.drawable.logo), ...) に差し替え可能）
        Text(
            text = "ロゴ",
            color = Color.White,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.Center)
        )

        // 3. 右下の Made by + ロゴマーク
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
            // 画像を用意したら Image(painter = painterResource(R.drawable.made_by_logo), ...) に差し替え可能
            Text(
                text = "fit",
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun FootprintGraphic(modifier: Modifier = Modifier) {
    // 画像ファイルなしでもすぐ動く足跡描画（後で画像リソースに差し替え可）
    val mustardColor = Color(0xFFB58918)
    Canvas(modifier = modifier.size(width = 30.dp, height = 48.dp)) {
        val w = size.width
        val h = size.height

        // かかと・土踏まず・足裏
        drawOval(
            color = mustardColor,
            topLeft = Offset(w * 0.24f, h * 0.62f),
            size = Size(w * 0.44f, h * 0.34f)
        )
        drawOval(
            color = mustardColor,
            topLeft = Offset(w * 0.16f, h * 0.28f),
            size = Size(w * 0.62f, h * 0.48f)
        )

        // 足指5本
        val toes = listOf(
            Triple(0.16f, 0.10f, 0.11f),
            Triple(0.35f, 0.06f, 0.09f),
            Triple(0.52f, 0.08f, 0.085f),
            Triple(0.68f, 0.12f, 0.08f),
            Triple(0.82f, 0.18f, 0.07f)
        )
        toes.forEach { (cx, cy, r) ->
            drawCircle(
                color = mustardColor,
                radius = w * r,
                center = Offset(w * cx, h * cy)
            )
        }
    }
}

@Composable
fun MainScreenView(onOpenSettings: () -> Unit) {
    var statusText by remember { mutableStateOf("未確認") }
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }

    // 写真選択ランチャー（権限なしでも使えるシステムフォトピッカー）
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        selectedImageUri = uri
        statusText = if (uri != null) "写真を選択済み: $uri" else "写真選択がキャンセルされました"
    }

    // 位置情報＋写真権限のまとめてリクエスト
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
    ) { results ->
        val locationGranted =
            results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                    results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val photoGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            results[Manifest.permission.READ_MEDIA_IMAGES] == true
        } else {
            results[Manifest.permission.READ_EXTERNAL_STORAGE] == true
        }
        statusText = "位置情報: ${if (locationGranted) "許可" else "拒否"} / 写真権限: ${if (photoGranted) "許可" else "拒否"}"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("メイン画面", style = MaterialTheme.typography.headlineMedium)
            Button(onClick = onOpenSettings) {
                Text("設定")
            }
        }

        Button(
            onClick = { permissionLauncher.launch(permissionsToRequest) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("位置情報と写真の権限を要求")
        }

        Button(
            onClick = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("アップロードする写真を選ぶ")
        }

        Text("状態: $statusText", style = MaterialTheme.typography.bodyMedium)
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