# 観光写真一致度判定システム — 第4・第5段階

batch_test.pyをターミナルで入力してください．使い方はbatch_test.pyに書いてます．

## 第4段階：MatchScoreCalculator

`MatchScoreCalculator`はOpenCVに依存せず、`PlaceComparator`と`CompositionComparator`の`ComparisonResult`を統合します。

- 最終スコア：`(場所スコア × 場所重み + 構図スコア × 構図重み) / 重み合計`
- 場所一致度が基準未満なら`NOT_MATCH`
- 場所一致度を満たし、構図一致度が基準未満なら`SAME_PLACE_DIFFERENT_COMPOSITION`
- 両方の基準を満たせば`MATCH`
- 比較器がデータ不足を報告した場合、または対応点・インライア数が不足した場合は`INSUFFICIENT_DATA`
- `MatchPolicy`で重みと閾値を変更可能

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
    place_weight=0.6,
    composition_weight=0.4,
    min_place_score=60,
    min_composition_score=65,
))
# place_result / composition_result は各ComparatorのComparisonResult
final_result = calculator.calculate(place_result, composition_result, evidence)
```

## 保存形式・安全性

NPZ内にはNumPy配列とJSONメタデータのみを保存し、pickleは使用しません。保存は一時ファイルへの書き込み後に置換します。IDは英数字で始まる英数字・ピリオド・アンダースコア・ハイフンに制限し、パストラバーサルを防ぎます。保存先ディレクトリはアプリ側でアクセス制御してください。

## テスト

```bash
# まず photo_matcher_stage4_5 フォルダへ移動
cd photo_matcher_stage4_5

# テストを実行
python -m unittest discover -s tests -v
```

`tests/__init__.py` を含めているため、テストフォルダをPythonのパッケージとして認識できます。IDEから実行する場合も、作業ディレクトリ（Working Directory）をこのプロジェクトのルートフォルダに設定してください。

## 注意

スコアは確率ではありません。重み・閾値は初期値であり、実際の観光写真（同一地点の構図違い、類似建物、昼夜・天候差、視点差）を使って調整してください。Android/ChaquopyではPC版OpenCVをそのまま使えるとは限らないため、Android側のOpenCV導入方法を別途確認してください。
