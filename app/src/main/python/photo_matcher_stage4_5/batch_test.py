#!/usr/bin/env python3
"""写真一致度判定の一括テスト。

1枚の参照写真に対して、「正解写真（MATCHになるべき）」フォルダと
「不正解写真（MATCHにならないべき）」フォルダの全画像を照合し、
判定精度・スコア分布・誤判定一覧をまとめて出力する。

フォルダ構成（デフォルト）:
    images/
        reference.jpg      参照写真（拡張子は何でも可）
        correct/           正解写真  約50枚
        incorrect/         不正解写真 約25枚

実行例:
    python batch_test.py
    python batch_test.py --reference images/ref.jpg --correct images/ok --incorrect images/ng
    python batch_test.py --accept-same-place      # 「同じ場所・構図違い」も正解扱いにする
    python batch_test.py --sweep                  # 閾値を振った場合の精度も表示
    python batch_test.py --min-place 55 --min-composition 60
"""
from __future__ import annotations

import argparse
import csv
import statistics
import sys
import tempfile
import time
from dataclasses import dataclass, asdict
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT))

from photo_matcher import MatchPolicy, MatchStatus, PhotoMatchService, ReferenceFeatureStore  # noqa: E402

IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".bmp", ".webp", ".tif", ".tiff"}
REFERENCE_ID = "batch_test_reference"
CORRECT, INCORRECT = "correct", "incorrect"


# --------------------------------------------------------------------------
# データ構造
# --------------------------------------------------------------------------
@dataclass
class Record:
    label: str                       # "correct" / "incorrect"
    file: str
    status: str = ""
    place_score: float | None = None
    composition_score: float | None = None
    final_score: float | None = None
    matched_count: int | None = None
    inlier_count: int | None = None
    inlier_ratio: float | None = None
    reprojection_error: float | None = None
    place_insufficient: bool = False
    composition_insufficient: bool = False
    reason: str = ""
    seconds: float = 0.0
    error: str = ""

    @property
    def is_error(self) -> bool:
        return bool(self.error)


# --------------------------------------------------------------------------
# 画像収集
# --------------------------------------------------------------------------
def collect_images(folder: Path) -> list[Path]:
    if not folder.is_dir():
        raise SystemExit(f"[エラー] フォルダが見つかりません: {folder}")
    files = sorted(p for p in folder.iterdir() if p.is_file())
    images = [p for p in files if p.suffix.lower() in IMAGE_EXTS]
    skipped = [p.name for p in files if p.suffix.lower() not in IMAGE_EXTS]
    if skipped:
        print(f"[警告] {folder.name}/ の非対応ファイルをスキップ: {', '.join(skipped[:5])}"
              + (" ..." if len(skipped) > 5 else ""))
    return images


def find_reference(arg: str | None, images_dir: Path) -> Path:
    if arg:
        p = Path(arg)
        if not p.is_file():
            raise SystemExit(f"[エラー] 参照写真が見つかりません: {p}")
        return p
    for p in sorted(images_dir.glob("reference.*")):
        if p.suffix.lower() in IMAGE_EXTS:
            return p
    raise SystemExit(
        f"[エラー] 参照写真が見つかりません。{images_dir}/reference.jpg を置くか --reference で指定してください。"
    )


# --------------------------------------------------------------------------
# 判定ロジック
# --------------------------------------------------------------------------
def is_positive(status: str, accept_same_place: bool) -> bool:
    """「一致」と予測したか。INSUFFICIENT_DATAは一致とみなさない。"""
    if status == MatchStatus.MATCH.value:
        return True
    return accept_same_place and status == MatchStatus.SAME_PLACE_DIFFERENT_COMPOSITION.value


def is_correct_judgement(rec: Record, accept_same_place: bool) -> bool:
    pos = is_positive(rec.status, accept_same_place)
    return pos if rec.label == CORRECT else not pos


# --------------------------------------------------------------------------
# 照合
# --------------------------------------------------------------------------
def run_one(service: PhotoMatchService, label: str, path: Path) -> Record:
    rec = Record(label=label, file=path.name)
    t0 = time.perf_counter()
    try:
        # 日本語パス対策: ファイルは自前でbytes読み込みして渡す
        result = service.compare(REFERENCE_ID, path.read_bytes())
    except Exception as e:  # 1枚の失敗で全体を止めない
        rec.error = f"{type(e).__name__}: {e}"
        rec.status = "ERROR"
        rec.seconds = time.perf_counter() - t0
        return rec
    rec.seconds = time.perf_counter() - t0
    d = result.details
    rec.status = result.status.value
    rec.place_score = result.place_score
    rec.composition_score = result.composition_score
    rec.final_score = result.final_score
    rec.matched_count = d.get("matched_count")
    rec.inlier_count = d.get("inlier_count")
    rec.inlier_ratio = d.get("inlier_ratio")
    rec.reprojection_error = d.get("reprojection_error")
    rec.place_insufficient = bool(d.get("place_metrics", {}).get("insufficient_data", False))
    rec.composition_insufficient = bool(d.get("composition_metrics", {}).get("insufficient_data", False))
    rec.reason = d.get("reason", "")
    return rec


# --------------------------------------------------------------------------
# 集計・表示
# --------------------------------------------------------------------------
def fmt(v, nd=1) -> str:
    return "-" if v is None else f"{v:.{nd}f}"


def confusion(records: list[Record], accept_same_place: bool):
    valid = [r for r in records if not r.is_error]
    tp = sum(1 for r in valid if r.label == CORRECT and is_positive(r.status, accept_same_place))
    fn = sum(1 for r in valid if r.label == CORRECT and not is_positive(r.status, accept_same_place))
    fp = sum(1 for r in valid if r.label == INCORRECT and is_positive(r.status, accept_same_place))
    tn = sum(1 for r in valid if r.label == INCORRECT and not is_positive(r.status, accept_same_place))
    return tp, fn, fp, tn


def metrics(tp, fn, fp, tn):
    total = tp + fn + fp + tn
    acc = (tp + tn) / total if total else 0.0
    prec = tp / (tp + fp) if (tp + fp) else 0.0
    rec = tp / (tp + fn) if (tp + fn) else 0.0
    f1 = 2 * prec * rec / (prec + rec) if (prec + rec) else 0.0
    return acc, prec, rec, f1


def print_rows(records: list[Record], accept_same_place: bool):
    print(f"\n{'判定':<3}{'正解/不正解':<10}{'状態':<34}{'場所':>6}{'構図':>6}{'総合':>6}"
          f"{'対応点':>7}{'ｲﾝﾗｲｱ':>7}{'秒':>6}  ファイル")
    print("-" * 110)
    for r in records:
        if r.is_error:
            print(f"{'ERR':<3}{r.label:<10}{r.status:<34}{'':>6}{'':>6}{'':>6}{'':>7}{'':>7}"
                  f"{r.seconds:>6.2f}  {r.file}  <- {r.error}")
            continue
        mark = "○" if is_correct_judgement(r, accept_same_place) else "×"
        print(f"{mark:<3}{r.label:<10}{r.status:<34}{fmt(r.place_score):>6}{fmt(r.composition_score):>6}"
              f"{fmt(r.final_score):>6}{str(r.matched_count if r.matched_count is not None else '-'):>7}"
              f"{str(r.inlier_count if r.inlier_count is not None else '-'):>7}{r.seconds:>6.2f}  {r.file}")


def stats_line(values: list[float]) -> str:
    if not values:
        return "データなし"
    return (f"min {min(values):5.1f} / 中央値 {statistics.median(values):5.1f} / "
            f"平均 {statistics.mean(values):5.1f} / max {max(values):5.1f}")


def print_summary(records: list[Record], policy: MatchPolicy, accept_same_place: bool):
    n_err = sum(1 for r in records if r.is_error)
    tp, fn, fp, tn = confusion(records, accept_same_place)
    acc, prec, rec, f1 = metrics(tp, fn, fp, tn)

    print("\n" + "=" * 110)
    print("集計")
    print("=" * 110)
    mode = "MATCH + SAME_PLACE_DIFFERENT_COMPOSITION" if accept_same_place else "MATCH のみ"
    print(f"「一致」とみなす判定 : {mode}")
    print(f"使用ポリシー         : 場所重み={policy.place_weight} 構図重み={policy.composition_weight} "
          f"場所閾値={policy.min_place_score} 構図閾値={policy.min_composition_score} "
          f"最小対応点={policy.min_matched_count} 最小インライア={policy.min_inlier_count}")
    if n_err:
        print(f"※ 読み込み/処理エラー {n_err} 件は精度の集計から除外")

    print("\n[混同行列]            予測:一致  予測:不一致")
    print(f"  正解写真(一致すべき)    {tp:>5}      {fn:>5}")
    print(f"  不正解写真(不一致べき)  {fp:>5}      {tn:>5}")
    print(f"\n  正解率(Accuracy)  : {acc * 100:5.1f}%  ({tp + tn}/{tp + fn + fp + tn})")
    print(f"  適合率(Precision) : {prec * 100:5.1f}%  （一致と判定したうち本当に正解だった割合）")
    print(f"  再現率(Recall)    : {rec * 100:5.1f}%  （正解写真を取りこぼさなかった割合）")
    print(f"  F1                : {f1 * 100:5.1f}%")
    if fp:
        print(f"  誤検出(FP)        : {fp} 件  ← 不正解写真を一致と判定")
    if fn:
        print(f"  見逃し(FN)        : {fn} 件  ← 正解写真を一致と判定できず")

    print("\n[判定内訳]")
    statuses = [s.value for s in MatchStatus]
    print(f"  {'':<12}" + "".join(f"{s[:28]:>30}" for s in statuses))
    for label, name in ((CORRECT, "正解写真"), (INCORRECT, "不正解写真")):
        group = [r for r in records if r.label == label and not r.is_error]
        print(f"  {name:<10}" + "".join(f"{sum(1 for r in group if r.status == s):>30}" for s in statuses))

    print("\n[スコア分布]（INSUFFICIENT_DATAを含む。閾値調整の目安）")
    for label, name in ((CORRECT, "正解写真"), (INCORRECT, "不正解写真")):
        group = [r for r in records if r.label == label and not r.is_error]
        print(f"  {name} 場所: {stats_line([r.place_score for r in group if r.place_score is not None])}")
        print(f"  {name} 構図: {stats_line([r.composition_score for r in group if r.composition_score is not None])}")
        print(f"  {name} ｲﾝﾗｲｱ数: "
              f"{stats_line([float(r.inlier_count) for r in group if r.inlier_count is not None])}")

    times = [r.seconds for r in records]
    if times:
        print(f"\n処理時間: 合計 {sum(times):.1f}秒 / 1枚平均 {statistics.mean(times):.2f}秒")

    bad = [r for r in records if not r.is_error and not is_correct_judgement(r, accept_same_place)]
    print(f"\n[誤判定一覧] {len(bad)} 件")
    for r in bad:
        kind = "見逃し(FN)" if r.label == CORRECT else "誤検出(FP)"
        print(f"  {kind} {r.file}: {r.status} 場所={fmt(r.place_score)} 構図={fmt(r.composition_score)} "
              f"対応点={r.matched_count} ｲﾝﾗｲｱ={r.inlier_count}  {r.reason}")
    errs = [r for r in records if r.is_error]
    if errs:
        print(f"\n[エラー一覧] {len(errs)} 件")
        for r in errs:
            print(f"  {r.label}/{r.file}: {r.error}")


# --------------------------------------------------------------------------
# 閾値スイープ（保存したスコアから再計算するので再照合は不要）
# --------------------------------------------------------------------------
def predict_with(rec: Record, policy: MatchPolicy, min_place: float, min_comp: float,
                 accept_same_place: bool) -> bool:
    """MatchScoreCalculatorと同じ判定順序を、保存済みスコアで再現する。"""
    if rec.place_insufficient:
        return False
    if (rec.matched_count or 0) < policy.min_matched_count or (rec.inlier_count or 0) < policy.min_inlier_count:
        return False
    if rec.place_score is None or rec.place_score < min_place:
        return False
    if rec.composition_insufficient or rec.composition_score is None:
        return False
    if accept_same_place:
        return True
    return rec.composition_score >= min_comp


def print_sweep(records: list[Record], policy: MatchPolicy, accept_same_place: bool, top: int = 8):
    valid = [r for r in records if not r.is_error]
    rows = []
    places = range(0, 101, 5)
    comps = [policy.min_composition_score] if accept_same_place else range(0, 101, 5)
    for mp in places:
        for mc in comps:
            tp = fn = fp = tn = 0
            for r in valid:
                pos = predict_with(r, policy, mp, mc, accept_same_place)
                if r.label == CORRECT:
                    tp, fn = (tp + 1, fn) if pos else (tp, fn + 1)
                else:
                    fp, tn = (fp + 1, tn) if pos else (fp, tn + 1)
            acc, prec, rc, f1 = metrics(tp, fn, fp, tn)
            rows.append((f1, acc, prec, mp, mc, tp, fn, fp, tn))
    # 同点なら現在の閾値に近いものを優先（極端な値ばかり並ぶのを避ける）
    rows.sort(key=lambda x: (-x[0], -x[2], abs(x[3] - policy.min_place_score) + abs(x[4] - policy.min_composition_score)))

    print("\n" + "=" * 110)
    print(f"閾値スイープ（F1上位{top}件、他の設定は現在値）")
    print("=" * 110)
    print(f"{'場所閾値':>8}{'構図閾値':>8}{'F1':>8}{'正解率':>8}{'適合率':>8}{'TP':>5}{'FN':>5}{'FP':>5}{'TN':>5}")
    for f1, acc, prec, mp, mc, tp, fn, fp, tn in rows[:top]:
        mc_s = "-" if accept_same_place else f"{mc}"
        print(f"{mp:>8}{mc_s:>8}{f1 * 100:>7.1f}%{acc * 100:>7.1f}%{prec * 100:>7.1f}%{tp:>5}{fn:>5}{fp:>5}{tn:>5}")
    print("※ 約75枚の同一データで探索した結果なので過学習の可能性があります。"
          "目安として使い、別の写真でも確認してください。")


# --------------------------------------------------------------------------
# CSV
# --------------------------------------------------------------------------
def write_csv(records: list[Record], path: Path, accept_same_place: bool):
    path.parent.mkdir(parents=True, exist_ok=True)
    fields = list(asdict(records[0]).keys()) + ["judged_correctly"]
    with open(path, "w", newline="", encoding="utf-8-sig") as f:  # Excelで文字化けしないBOM付き
        w = csv.DictWriter(f, fieldnames=fields)
        w.writeheader()
        for r in records:
            row = asdict(r)
            row["judged_correctly"] = "" if r.is_error else is_correct_judgement(r, accept_same_place)
            w.writerow(row)


# --------------------------------------------------------------------------
# main
# --------------------------------------------------------------------------
def parse_args() -> argparse.Namespace:
    d = MatchPolicy()
    ap = argparse.ArgumentParser(description="写真一致度判定の一括テスト",
                                 formatter_class=argparse.RawDescriptionHelpFormatter, epilog=__doc__)
    ap.add_argument("--images-dir", default=str(ROOT / "images"), help="画像フォルダ（デフォルト: ./images）")
    ap.add_argument("--reference", help="参照写真のパス（省略時は images/reference.*）")
    ap.add_argument("--correct", help="正解写真フォルダ（デフォルト: images/correct）")
    ap.add_argument("--incorrect", help="不正解写真フォルダ（デフォルト: images/incorrect）")
    ap.add_argument("--accept-same-place", action="store_true",
                    help="SAME_PLACE_DIFFERENT_COMPOSITIONも「一致」とみなす")
    ap.add_argument("--sweep", action="store_true", help="場所/構図閾値を振った場合の精度を表示")
    ap.add_argument("--output", help="結果CSVの出力先（デフォルト: results/batch_test_日時.csv）")
    ap.add_argument("--no-csv", action="store_true", help="CSVを出力しない")
    ap.add_argument("--quiet", action="store_true", help="画像ごとの行を省略し、集計のみ表示")
    ap.add_argument("--store", help="参照特徴量の保存先。省略時は一時フォルダ（終了時に自動削除）")
    ap.add_argument("--place-weight", type=float, default=d.place_weight)
    ap.add_argument("--composition-weight", type=float, default=d.composition_weight)
    ap.add_argument("--min-place", type=float, default=d.min_place_score)
    ap.add_argument("--min-composition", type=float, default=d.min_composition_score)
    ap.add_argument("--min-matched", type=int, default=d.min_matched_count)
    ap.add_argument("--min-inliers", type=int, default=d.min_inlier_count)
    return ap.parse_args()


def main() -> int:
    for stream in (sys.stdout, sys.stderr):  # 文字コードで落ちないように
        try:
            stream.reconfigure(errors="replace")
        except Exception:
            pass

    args = parse_args()
    images_dir = Path(args.images_dir)
    reference = find_reference(args.reference, images_dir)
    correct_dir = Path(args.correct) if args.correct else images_dir / "correct"
    incorrect_dir = Path(args.incorrect) if args.incorrect else images_dir / "incorrect"
    correct_imgs = collect_images(correct_dir)
    incorrect_imgs = collect_images(incorrect_dir)
    if not correct_imgs and not incorrect_imgs:
        raise SystemExit("[エラー] テスト画像が1枚もありません。")

    try:
        policy = MatchPolicy(
            place_weight=args.place_weight, composition_weight=args.composition_weight,
            min_place_score=args.min_place, min_composition_score=args.min_composition,
            min_matched_count=args.min_matched, min_inlier_count=args.min_inliers,
        )
    except ValueError as e:
        raise SystemExit(f"[エラー] ポリシー設定が不正です: {e}")

    print(f"参照写真   : {reference}")
    print(f"正解写真   : {correct_dir}  ({len(correct_imgs)}枚)")
    print(f"不正解写真 : {incorrect_dir}  ({len(incorrect_imgs)}枚)")

    tmp = None
    if args.store:
        store_dir = Path(args.store)
    else:
        tmp = tempfile.TemporaryDirectory(prefix="photo_matcher_test_")
        store_dir = Path(tmp.name)

    try:
        service = PhotoMatchService(ReferenceFeatureStore(store_dir), policy=policy)
        try:
            service.register_reference(REFERENCE_ID, reference.read_bytes(), overwrite=True)
        except Exception as e:
            raise SystemExit(f"[エラー] 参照写真を登録できませんでした: {e}")

        jobs = [(CORRECT, p) for p in correct_imgs] + [(INCORRECT, p) for p in incorrect_imgs]
        records: list[Record] = []
        for i, (label, path) in enumerate(jobs, 1):
            if args.quiet:
                print(f"\r照合中 {i}/{len(jobs)}", end="", flush=True)
            records.append(run_one(service, label, path))
        if args.quiet:
            print()
    finally:
        if tmp:
            tmp.cleanup()

    if not args.quiet:
        print_rows(records, args.accept_same_place)
    print_summary(records, policy, args.accept_same_place)
    if args.sweep:
        print_sweep(records, policy, args.accept_same_place)

    if not args.no_csv:
        out = Path(args.output) if args.output else ROOT / "results" / f"batch_test_{datetime.now():%Y%m%d_%H%M%S}.csv"
        write_csv(records, out, args.accept_same_place)
        print(f"\n詳細結果をCSVに保存しました: {out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
