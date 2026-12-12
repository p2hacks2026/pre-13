# 観光写真一致度判定システム — 第4・第5段階

python batch_test.pyをターミナルで入力してください．使い方はbatch_test.pyに書いてます．

## 第4段階：MatchScoreCalculator

`MatchScoreCalculator`は`PlaceComparator`と`CompositionComparator`の比較結果を統合し、最終スコアと判定状態を返します。

### スコアの算出方法

- 場所一致度：0～100点
- 構図一致度：0～100点
- 合計スコア：`場所一致度 + 構図一致度`（0～200点）
- 一致判定の初期閾値：70点／200点
- 合計スコアが70点以上なら`MATCH`、70点未満なら`NOT_MATCH`
- 比較器がデータ不足を報告した場合、または対応点・インライア数が最低数に満たない場合は`INSUFFICIENT_DATA`

場所点と構図点を単純加算するため、片方のスコアが低くても、もう片方が高ければ合計70点以上となる場合があります。

`MatchPolicy`で閾値と最低対応点数を変更できます。

## 第5段階：保存・サービス

- `ReferenceFeatureStore`：`FeatureSet`を圧縮NPZで保存。メタデータはJSON文字列として保存し、`allow_pickle=False`で読み込む。
- `OpenCVImageDecoder`：NumPy配列、画像ファイルパス、画像bytesに対応し、BGR uint8へ統一。
- `PhotoMatchService`：参照写真登録、保存済み特徴量の読込、候補写真の特徴抽出、照合、場所・構図比較、最終判定を一括実行。
- 参照特徴量は登録時に一度だけ抽出し、候補写真との照合時には再抽出しない。

## インストール

```bash
python -m pip install numpy opencv-python
```

GUI不要環境では`opencv-python-headless`を選択してください（両方を同時に入れない）。

## 使用例

```python
from photo_matcher import ReferenceFeatureStore, PhotoMatchService

store = ReferenceFeatureStore("data/reference_features")
service = PhotoMatchService(store)

# 参照写真は登録時に特徴抽出され、NPZへ保存される。
service.register_reference("hakodate_night_view", "images/reference.jpg")

# 候補写真は比較時に抽出。参照側は保存済み特徴量を再利用。
result = service.compare("hakodate_night_view", "images/candidate.jpg")
print(result.status.value)
print("場所:", result.place_score)
print("構図:", result.composition_score)
print("総合:", result.final_score)
print(result.details)
```

NumPy配列や画像bytesも入力できます。登録済みIDを上書きする場合は`overwrite=True`を指定します。

## 個別クラスを使う場合

```python
from photo_matcher import MatchScoreCalculator, MatchPolicy

calculator = MatchScoreCalculator(MatchPolicy(
    min_total_score=70,  # 場所点＋構図点の一致判定閾値（最大200点）
    min_matched_count=8, # Ratio Test後に必要な対応点数
    min_inlier_count=6,  # RANSAC後に必要なインライア数
))
# place_result / composition_result は各ComparatorのComparisonResult
final_result = calculator.calculate(place_result, composition_result, evidence)
print(final_result.final_score)  # 0～200点
print(final_result.status.value)
```

## コードコメント・Docstring

クラスや関数のDocstringはNumPyスタイルを基本とし、引数の意味、戻り値、処理内容、必要に応じて例外や注意事項を記載しています。各設定クラスでは、パラメータの意味・単位・スコアへの影響を説明しています。

## 保存形式・安全性

NPZ内にはNumPy配列とJSONメタデータのみを保存し、pickleは使用しません。保存は一時ファイルへの書き込み後に置換します。IDは英数字で始まる英数字・ピリオド・アンダースコア・ハイフンに制限し、パストラバーサルを防ぎます。保存先ディレクトリはアプリ側でアクセス制御してください。

## 動作確認

このアーカイブには独立したunittest用の`tests`フォルダは含まれていません。複数画像の評価には、`images/reference.*`、`images/correct/`、`images/incorrect/`を用意して次を実行してください。

```bash
python batch_test.py
```

合計スコア閾値を変更する場合は、例えば次のように指定します。

```bash
python batch_test.py --min-total-score 70
```


## 注意

スコアは確率ではありません。合計70点という閾値は初期設定です。実際の観光写真（同一地点の構図違い、類似建物、昼夜・天候差、視点差）を使って調整してください。Android/ChaquopyではPC版OpenCVをそのまま使えるとは限らないため、Android側のOpenCV導入方法を別途確認してください。
