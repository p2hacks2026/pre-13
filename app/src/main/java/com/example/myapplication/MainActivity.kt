package com.example.myapplication // ← 元のパッケージ名のままにしてください

import android.Manifest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.chaquo.python.PyException
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppScreen {
    Splash,
    Main,
    Settings
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (!Python.isStarted()) {
            Python.start(AndroidPlatform(this))
        }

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
        delay(1200)
        currentScreen = AppScreen.Main
    }

    when (currentScreen) {
        AppScreen.Splash -> SplashScreenView()
        AppScreen.Main -> MainScreenView(
            photoMatcherBridge = photoMatcherBridge,
            bridgeInitError = bridgeInitError,
            onOpenSettings = { currentScreen = AppScreen.Settings }
        )
        AppScreen.Settings -> SettingsScreenView(
            onBack = { currentScreen = AppScreen.Main }
        )
    }
}

@Composable
fun SplashScreenView() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "APP LOGO",
                style = MaterialTheme.typography.headlineLarge
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text("起動中...", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun MainScreenView(
    photoMatcherBridge: PhotoMatcherBridge?,
    bridgeInitError: String?,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val referenceId = "target_ref_01"

    var statusText by remember { mutableStateOf("基準画像を選んでください") }
    var referenceUri by remember { mutableStateOf<Uri?>(null) }
    var candidateUri by remember { mutableStateOf<Uri?>(null) }
    var matchResult by remember { mutableStateOf<MatchSummary?>(null) }
    var isProcessing by remember { mutableStateOf(false) }

    val isEngineReady = photoMatcherBridge != null && !isProcessing

    // ① 基準画像（お手本）の選択ランチャー
    val referencePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) {
            statusText = "基準画像の選択がキャンセルされました"
            return@rememberLauncherForActivityResult
        }
        referenceUri = uri
        matchResult = null

        if (photoMatcherBridge == null) {
            statusText = "画像エンジン準備中です。少し待ってから再度お試しください。"
            return@rememberLauncherForActivityResult
        }

        isProcessing = true
        statusText = "基準画像を登録中..."
        scope.launch(Dispatchers.IO) {
            try {
                photoMatcherBridge.registerReference(referenceId, uri, context)
                withContext(Dispatchers.Main) {
                    statusText = "基準画像を登録しました。次に候補画像を選んでください。"
                }
            } catch (e: PyException) {
                withContext(Dispatchers.Main) {
                    statusText = "基準画像の登録エラー: ${e.message}"
                }
            } finally {
                withContext(Dispatchers.Main) {
                    isProcessing = false
                }
            }
        }
    }

    // ② 候補画像（比較したい写真）の選択ランチャー
    val candidatePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) {
            statusText = "候補画像の選択がキャンセルされました"
            return@rememberLauncherForActivityResult
        }
        candidateUri = uri

        if (referenceUri == null) {
            statusText = "先に「① 基準画像を選ぶ」からお手本写真を登録してください。"
            return@rememberLauncherForActivityResult
        }

        val bridge = photoMatcherBridge // Variable is same as 'photoMatcherBridge' and can be inlined
        if (bridge == null) {
            statusText = "画像エンジン準備中です。少し待ってから再度お試しください。"
            return@rememberLauncherForActivityResult
        }

        isProcessing = true
        statusText = "画像を比較中..."
        scope.launch(Dispatchers.IO) {
            try {
                val summary = bridge.compareSingleImage(
                    referenceId = referenceId,
                    candidateUri = uri,
                    context = context
                )
                withContext(Dispatchers.Main) {
                    matchResult = summary
                    statusText = "比較完了: ${summary?.status ?: "結果なし"}"
                }
            } catch (e: PyException) {
                withContext(Dispatchers.Main) {
                    statusText = "比較エラー: ${e.message}"
                }
            } finally {
                withContext(Dispatchers.Main) {
                    isProcessing = false
                }
            }
        }
    }

    // 位置情報＋写真権限のリクエスト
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
            .verticalScroll(rememberScrollState())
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

        if (bridgeInitError != null) {
            Text(
                text = "エンジン初期化エラー: $bridgeInitError",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        } else if (photoMatcherBridge == null) {
            Text(
                text = "画像エンジン準備中...",
                style = MaterialTheme.typography.bodySmall
            )
        }

        // ① 基準画像選択ボタン
        Button(
            onClick = {
                referencePickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            enabled = isEngineReady,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("① 基準画像（お手本）を選ぶ")
        }
        Text(
            text = "基準画像: ${referenceUri?.lastPathSegment ?: "未選択"}",
            style = MaterialTheme.typography.bodySmall
        )

        // ② 候補画像選択ボタン
        Button(
            onClick = {
                candidatePickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            enabled = isEngineReady && referenceUri != null,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("② 候補画像（比較したい写真）を選ぶ")
        }
        Text(
            text = "候補画像: ${candidateUri?.lastPathSegment ?: "未選択"}",
            style = MaterialTheme.typography.bodySmall
        )

        // 判定結果カード
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("判定: ${matchResult?.status ?: "-"}")
                Text("総合スコア: ${matchResult?.finalScore?.let { "%.3f".format(it) } ?: "-"}")
                Text("場所スコア: ${matchResult?.placeScore?.let { "%.3f".format(it) } ?: "-"}")
                Text("構図スコア: ${matchResult?.compositionScore?.let { "%.3f".format(it) } ?: "-"}")
            }
        }

        Text("状態: $statusText", style = MaterialTheme.typography.bodyMedium)

        HorizontalDivider()

        Button(
            onClick = { permissionLauncher.launch(permissionsToRequest) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("位置情報と写真の権限を要求")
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