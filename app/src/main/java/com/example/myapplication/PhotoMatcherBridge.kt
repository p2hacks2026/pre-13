package com.example.myapplication

import android.content.Context
import android.net.Uri
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import java.io.File

class PhotoMatcherBridge(context: Context) {

    private val py: Python = Python.getInstance()
    private val service: PyObject
    private val parentDirectoryName: String = "photo_matcher-20261212T062949Z-1-001.photo_matcher"

    init {
        // 1. 特徴量(.npz)の保存先としてアプリ専用ディレクトリを指定
        val storeDir = File(context.filesDir, "photo_matcher_store").apply { mkdirs() }
        val storageModule = py.getModule("$parentDirectoryName.photo_matcher.storage.reference_feature_store")
        val store = storageModule.callAttr("ReferenceFeatureStore", storeDir.absolutePath)

        // 2. PhotoMatchService を初期化
        val serviceModule = py.getModule("$parentDirectoryName.photo_matcher.services.photo_match_service")
        service = serviceModule.callAttr("PhotoMatchService", store)
    }

    /**
     * 参照画像（基準となる1枚）を登録する
     * @param referenceId 英数字で始まる1〜128文字のID（英数字と . _ - のみ使用可）
     */
    fun registerReferenceByUri(referenceId: String, imageUri: Uri, context: Context) {
        val pyBytes = uriToPyBytes(imageUri, context) ?: return
        // overwrite = true で同じIDの上書きを許可
        service.callAttr("register_reference", referenceId, pyBytes, true)
    }

    fun registerReferenceByBytes(referenceId: String, bytes: ByteArray, context: Context) {
        service.callAttr("register_reference", referenceId, bytes, true)
    }

    /**
     * 候補画像1枚を登録済みの参照画像と比較する
     */
    fun compareSingleImage(referenceId: String, candidateUri: Uri, context: Context): MatchSummary? {
        val pyBytes = uriToPyBytes(candidateUri, context) ?: return null

        // compare(reference_id, candidate_image) を呼び出し
        val result: PyObject = service.callAttr("compare", referenceId, pyBytes)

        // MatchResult の各フィールドを取得
        val statusEnum = result.get("status")
        val statusValue = statusEnum?.get("value")?.toString() ?: "UNKNOWN"
        val placeScore = result.get("place_score")?.toDouble()
        val compositionScore = result.get("composition_score")?.toDouble()
        val finalScore = result.get("final_score")?.toDouble()

        return MatchSummary(
            status = statusValue, // "MATCH", "SAME_PLACE_DIFFERENT_COMPOSITION", "NOT_MATCH", "INSUFFICIENT_DATA"
            placeScore = placeScore,
            compositionScore = compositionScore,
            finalScore = finalScore
        )
    }

    private fun uriToPyBytes(uri: Uri, context: Context): PyObject? {
        val imageBytes: ByteArray = context.contentResolver.openInputStream(uri)?.use {
            it.readBytes()
        } ?: return null

        // Kotlinの ByteArray を Python の bytes 型に変換して TypeError を防ぐ
        return py.builtins.callAttr("bytes", imageBytes)
    }
}

data class MatchSummary(
    val status: String,
    val placeScore: Double?,
    val compositionScore: Double?,
    val finalScore: Double?
)
