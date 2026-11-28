package com.outbox.factcheck.analysis

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.tasks.await
import java.io.Closeable

/** All on-device ML Kit models. Bundled — no downloads, no network, nothing leaves the phone. */
class Detectors : Closeable {

    private val faceAccurate = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
            .setMinFaceSize(0.04f)
            .build()
    )
    private val faceFast = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setMinFaceSize(0.06f)
            .build()
    )
    private val labeler = ImageLabeling.getClient(
        ImageLabelerOptions.Builder().setConfidenceThreshold(0.3f).build()
    )
    private val pose = PoseDetection.getClient(
        PoseDetectorOptions.Builder().setDetectorMode(PoseDetectorOptions.SINGLE_IMAGE_MODE).build()
    )
    private val segmenter = Segmentation.getClient(
        SelfieSegmenterOptions.Builder().setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE).build()
    )

    suspend fun faces(v: VariantImage, accurate: Boolean = true): List<FaceObs> {
        val bmp = v.bitmap
        val img = InputImage.fromBitmap(bmp, 0)
        val result = runCatching { (if (accurate) faceAccurate else faceFast).process(img).await() }.getOrNull() ?: return emptyList()
        val w = bmp.width.toFloat(); val h = bmp.height.toFloat()
        return result.map { f ->
            val r = f.boundingBox
            FaceObs(
                box = v.mapBack(Box(r.left / w, r.top / h, r.right / w, r.bottom / h).clamp()),
                variant = v.variant,
                eyesOpen = listOfNotNull(f.leftEyeOpenProbability, f.rightEyeOpenProbability).takeIf { it.isNotEmpty() }?.average()?.toFloat(),
                smiling = f.smilingProbability,
                headTilt = f.headEulerAngleZ
            )
        }
    }

    private val torso = intArrayOf(
        PoseLandmark.LEFT_SHOULDER, PoseLandmark.RIGHT_SHOULDER, PoseLandmark.LEFT_HIP, PoseLandmark.RIGHT_HIP,
        PoseLandmark.NOSE, PoseLandmark.LEFT_ELBOW, PoseLandmark.RIGHT_ELBOW, PoseLandmark.LEFT_KNEE, PoseLandmark.RIGHT_KNEE
    )

    suspend fun body(v: VariantImage, minLikelihood: Float): BodyObs? {
        val bmp = v.bitmap
        val p = runCatching { pose.process(InputImage.fromBitmap(bmp, 0)).await() }.getOrNull() ?: return null
        val pts = torso.toList().mapNotNull { p.getPoseLandmark(it) }.filter { it.inFrameLikelihood >= 0.6f }
        if (pts.size < 4) return null
        val likelihood = pts.map { it.inFrameLikelihood }.average().toFloat()
        if (likelihood < minLikelihood) return null
        val w = bmp.width.toFloat(); val h = bmp.height.toFloat()
        val xs = pts.map { it.position.x / w }; val ys = pts.map { it.position.y / h }
        val pad = 0.04f
        val box = Box(xs.min() - pad, ys.min() - pad, xs.max() + pad, ys.max() + pad).clamp()
        // A real body has some extent; a few collapsed points is noise.
        if (box.width < 0.03f || box.height < 0.03f) return null
        return BodyObs(v.mapBack(box), v.variant, likelihood)
    }

    /** Fraction of the frame the person-segmenter is confident is a human. */
    suspend fun personCoverage(bmp: Bitmap): Float {
        val mask = runCatching { segmenter.process(InputImage.fromBitmap(bmp, 0)).await() }.getOrNull() ?: return 0f
        val buf = mask.buffer
        buf.rewind()
        val n = mask.width * mask.height
        if (n == 0) return 0f
        var confident = 0
        for (i in 0 until n) if (buf.float > 0.85f) confident++
        return confident.toFloat() / n
    }

    suspend fun labels(bmp: Bitmap): List<LabelObs> =
        runCatching { labeler.process(InputImage.fromBitmap(bmp, 0)).await() }.getOrNull()
            ?.map { LabelObs(it.text, it.confidence) } ?: emptyList()

    override fun close() {
        runCatching { faceAccurate.close() }
        runCatching { faceFast.close() }
        runCatching { labeler.close() }
        runCatching { pose.close() }
        runCatching { segmenter.close() }
    }
}

fun Box.clamp() = Box(left.coerceIn(0f, 1f), top.coerceIn(0f, 1f), right.coerceIn(0f, 1f), bottom.coerceIn(0f, 1f))
