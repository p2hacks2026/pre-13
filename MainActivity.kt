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
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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

    // 起動時にロゴを1.2秒表示してメイン画面へ
    LaunchedEffect(Unit) {
        delay(1200)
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

@Composable
fun SplashScreenView() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // 自前ロゴ画像を使う場合は Image(painter = painterResource(R.drawable.logo), ...) に置き換え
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