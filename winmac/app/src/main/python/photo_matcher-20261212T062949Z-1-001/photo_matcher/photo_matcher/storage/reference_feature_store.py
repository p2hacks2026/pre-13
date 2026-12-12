"""FeatureSetをpickleなしのNPZ形式で安全に保存・再利用する。"""
from __future__ import annotations
import json
import os
import re
import tempfile
from pathlib import Path
import numpy as np
from ..models import FeatureSet


class ReferenceFeatureStore:
    """参照画像の特徴量をNPZ形式で安全に保存・読み込みする。"""
    FORMAT_VERSION = 1

    def __init__(self, root_dir: str | os.PathLike):
        """保存先ディレクトリを設定する。

        Parameters
        ----------
        root_dir : str or os.PathLike
            特徴量ファイルを格納するディレクトリ。
        """
        self.root_dir = Path(root_dir)
        self.root_dir.mkdir(parents=True, exist_ok=True)

    @staticmethod
    def _validate_id(reference_id: str) -> str:
        value = str(reference_id)
        if not value or not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_.-]{0,127}", value):
            raise ValueError("reference_idは英数字で始まる1～128文字の英数字・._-にしてください")
        if value in {".", ".."}:
            raise ValueError("不正なreference_idです")
        return value

    def _path(self, reference_id: str) -> Path:
        return self.root_dir / f"{self._validate_id(reference_id)}.npz"

    def save(self, reference_id: str, features: FeatureSet) -> Path:
        """特徴量をNPZファイルへ保存し、保存先パスを返す。"""
        if not isinstance(features, FeatureSet):
            raise TypeError("featuresにはFeatureSetを指定してください")
        target = self._path(reference_id)
        metadata = {
            "format_version": self.FORMAT_VERSION,
            "image_width": int(features.image_width),
            "image_height": int(features.image_height),
            "extractor_name": features.extractor_name,
            "extractor_config": features.extractor_config,
        }
        try:
            metadata_json = json.dumps(metadata, ensure_ascii=False, separators=(",", ":"))
        except (TypeError, ValueError) as exc:
            raise ValueError(f"extractor_configをJSON化できません: {exc}") from exc

        # 同一ディレクトリ内の一時ファイルから置換し、途中書き込みの破損を避ける。
        fd, temp_name = tempfile.mkstemp(prefix=f".{target.stem}_", suffix=".npz", dir=self.root_dir)
        os.close(fd)
        try:
            with open(temp_name, "wb") as stream:
                np.savez_compressed(
                    stream,
                    keypoints=np.asarray(features.keypoints, dtype=np.float32),
                    descriptors=np.asarray(features.descriptors),
                    metadata=np.asarray(metadata_json),
                )
            os.replace(temp_name, target)
        except Exception:
            try:
                os.unlink(temp_name)
            except OSError:
                pass
            raise
        return target

    def load(self, reference_id: str) -> FeatureSet:
        """指定IDのNPZファイルを読み込みFeatureSetを復元する。"""
        path = self._path(reference_id)
        if not path.is_file():
            raise FileNotFoundError(f"参照特徴量がありません: {reference_id}")
        try:
            with np.load(path, allow_pickle=False) as data:
                keypoints = np.array(data["keypoints"], copy=True)
                descriptors = np.array(data["descriptors"], copy=True)
                metadata_raw = data["metadata"].item()
            metadata = json.loads(str(metadata_raw))
        except Exception as exc:
            raise ValueError(f"参照特徴量ファイルを読み込めません: {path.name}") from exc

        if metadata.get("format_version") != self.FORMAT_VERSION:
            raise ValueError("未対応のFeatureSetファイル形式です")
        return FeatureSet(
            keypoints=keypoints,
            descriptors=descriptors,
            image_width=int(metadata["image_width"]),
            image_height=int(metadata["image_height"]),
            extractor_name=str(metadata["extractor_name"]),
            extractor_config=dict(metadata.get("extractor_config", {})),
        )

    def exists(self, reference_id: str) -> bool:
        """指定IDの特徴量ファイルが存在するか確認する。"""
        return self._path(reference_id).is_file()

    def delete(self, reference_id: str) -> bool:
        """指定IDの特徴量ファイルを削除する。"""
        path = self._path(reference_id)
        if not path.exists():
            return False
        path.unlink()
        return True

    def list_ids(self) -> list[str]:
        """保存済み特徴量ファイルのID一覧を返す。"""
        return sorted(path.stem for path in self.root_dir.glob("*.npz") if path.is_file())
