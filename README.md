# P2HACKS2025 Pre-13 FIT アピールシート

## プロダクト名 PHOTRIP(フォトリップ)

ロゴ--->
<img width="200" height="200" alt="47258051c4104b83" src="https://github.com/user-attachments/assets/c0fd1dae-0d7c-42d8-9ffa-35e2b3bf5228" />

由来：PHOTO+TRIPの造語<br>
TRAVELは単に「旅」という意味があるが、TRIPは特定の目的や行き先がある「比較的短期間の旅行・お出かけ」を意味する。<br>
写真のためにちょっとしたお出かけをすることも、このアプリの楽しみの一つ。<br>
フォトリップの中に「トリ」がいるため、イメージキャラのシマエナガとも関連付けしている。

## コンセプト

本質：「？」から「！」にする体験を提供する<br>
発想：見つけたヒントから場所を探す楽しさを提供する

<img width="640" alt="スライド8" src="https://github.com/user-attachments/assets/9c971b2f-e0ef-424f-91fb-a670723704f7" /><br>
<img width="640" alt="スライド9" src="https://github.com/user-attachments/assets/c683949b-eaeb-4891-951b-2eabe8cc4c3c" /><br>
<img width="640" alt="スライド10" src="https://github.com/user-attachments/assets/be664123-aadd-450b-9baf-3ac469cb81a0" />

## 対象ユーザー

対象となるユーザーは「その場所をよく知らない人」と「その場所を知っているが、すべてを知っているわけではない人」です。

「その場所をよく知らない人」には「よく知るきっかけ」として楽しみながら知ってほしいですし、<br>
「その場所を知っている人」には「新たな気づきを得るきっかけ」として楽しめるよう設計しています。

今回はハッカソンであるため、規模を絞った結果、未来大学構内が舞台です。そのため、オープンキャンパスで訪れた学生さん、来学した方、すでに未来大を見慣れた未来大生をターゲットにしています。

コンセプト的には函館市内まで拡大し、函館へ訪れた観光客の方から、函館市民などをターゲットすることもできると考えています。

## 利用の流れ

起動すると足跡とロゴがお出迎えしてくれます。

そこから初期画面が開き、進捗率、写真などの運営(我々)からの情報提示が行われます。

下のUIとしては「みつける」、「さがす」、「ふりかえる」と上部に設定がありシンプルなつくりになっています。

* **「みつける」**<br>
  カメラを起動し、撮影をすることができます。
* **「さがす」**<br>
  手がかりになるマップを開くことが出来ます。(今回は未来大学に絞っているので、自分の目と足で探す体験が中心になります)
* **「ふりかえる」**<br>
  すでに正解し、撮影し終わった場所の説明や撮影した写真のアーカイブになっています。
* **設定**<br>
  位置情報等の設定や、(余裕があれば)ライトモードとダークモードの切り替えを行うことができます。

## 推しポイント

遊び、アプリ体験の「**核**」が極限まで洗練されているため、ヒントを見つける時、探す時、場所を見つけた時、すべてに楽しさを見いだせるように設計されています。

なぜなら開発のときに遊びの「**核**」を最重要視し、法則性を定めたからです。

法則性は以下の通りです。

1. 撮影場所がユニークであること(1か所に定まること)
2. 大きいメインヒントと場所の特定につながるサブヒントが有ること
3. x(東西), y(南北), z(高さ)のうち2つ明かされていること
4. 文字や数字、イラストなどはすべて見せないこと

<img width="640" alt="スライド19" src="https://github.com/user-attachments/assets/76800ac8-0dde-4656-af33-256a5760402c" />

また「**正解**」はもちろん「**正解**」として返しますが、本来「**不正解**」となりそうな写真にも「**正解**」を与えることがあります。

これは設計上の妥協、割り切りでもありますが、ある程度の「ユーザーのズル」や「たまたま」も許容する、という別の楽しみも残すという結果となり、厳密に修正することはしませんでした。

そのため、ギリギリを狙うとか、似たような構図を見つけて撮影してみるのも「アリ」です。<br>
(そんな簡単に「正解」とは認めませんが！)

## スクリーンショット(任意)

<img width="119.8" height="253.9" alt="Screenshot_20261212_225322" src="https://github.com/user-attachments/assets/b1104b12-5c33-4bc0-891d-2dbfda796b7f" />
<img width="119.8" height="253.9" alt="Screenshot_20261212_225334" src="https://github.com/user-attachments/assets/a4b5da92-a331-4e54-8457-d5ec102fe9c9" />
<img width="119.8" height="253.9" alt="Screenshot_20261212_225348" src="https://github.com/user-attachments/assets/6e5dd670-e8b3-401f-a0c3-37a6f24341a1" />
<img width="119.8" height="253.9" alt="Screenshot_20261212_225400" src="https://github.com/user-attachments/assets/aa2730f3-77d7-44d7-9e05-e0017e6c6122" />




## 開発体制

### 役割分担

全体的な指示を出すディレクターやフロントエンドであるアプリの画面実装、プレゼン、などのプロダクト以外の必要なものの用意はWinmacが行いました。

またUI、UXやアイコンなどデザイン領域はおーまが担当し、鳥のイラストや画像判定などの根幹のシステム(バックエンド)はサンサンが担当しています。

ひりゅうはバックエンドとフロントエンドを繋ぐ橋渡し役を担い、両方の知識や内容を把握する中間管理職的なポジションを担当しました。

### 開発における工夫した点

相互報告の徹底や、リクエスト、進捗状況などを逐一確認したため、認識の齟齬が起きることはほとんどありませんでした。これは開発という複数人が関わるプロジェクトにとっては非常に大事なことだと思います。<br>
これからのプロジェクト学習や社会でもかならず糧となると確信しています。

また誰かを責めたりすることはなく、一人の負担になっている場合は他の人が兼任したり、何が問題かをチーム全体で共有して解決を図りました。

また技術的な工夫としては以下の通りです。

* ハッカソンという短期的な開発なため、マップをGoogle map(使用量により有料)ではなく、無料のOpenStreetMapを使用しています。(無駄に風呂敷を広げない)
* できるだけ端末内で処理を完結させました。サーバーとの通信や処理は作業量が多くなりますし、安定した動作を実現させるにはより多くのリソース(労力、時間、デバック、バグ取りなど)が必要になるからです。

## 開発技術

### 利用したプログラミング言語

* Kotlin(アプリのメイン)
* Python(OpenCVの画像認識)

### 利用したフレームワーク・ライブラリ

* **Jetpack Compose（Material 3 / Foundation / Activity Compose）**
  * 宣言的UIの構築全般（`SplashScreenView`、`MainScreenView`、`CurrentLocationMapView`、`PhotoPreviewDialog`、カルーセルの `HorizontalPager`、リング描画の `Canvas`、ピンチ操作の `pointerInput` / `detectTransformGestures` など）
* **osmdroid**
  * OpenStreetMapベースの地図表示・マーカー配置・タイルキャッシュ制御（`MapView`、`GeoPoint`、`Marker`、`TileSourceFactory`、`Configuration`）
* **Google Play services Location（Fused Location Provider）**
  * 現在地の取得（`LocationServices.getFusedLocationProviderClient`、`lastLocation`）
* **AndroidX Core / Activity（FileProvider / Activity Result APIs）**
  * 権限確認・要求（`ContextCompat`、`ActivityResultContracts.RequestPermission` / `RequestMultiplePermissions`）、フォトピッカー（`PickVisualMedia`）、外部カメラアプリ連携（`TakePicture`）、一時画像共有用の `FileProvider`
* **Kotlin Coroutines**
  * 画面遷移や足跡アニメーションの遅延実行（`LaunchedEffect`、`delay`）

### その他開発に使用したツール・サービス

* Gemini
* GitHub
* Claude
* ChatGPT
* アイビスペイント
* Discord
* PowerPoint
* Obsidian
* Android Studio
