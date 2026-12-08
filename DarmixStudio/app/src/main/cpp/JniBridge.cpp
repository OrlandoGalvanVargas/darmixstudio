#include <jni.h>

#include <algorithm>
#include <cmath>

#include <memory>
#include <string>
#include <vector>

#include "AudioEngine.h"
#include "Expander.h"
#include "MatchEq.h"
#include "Punch.h"
#include "TrackProcessor.h"

namespace {

AudioEngine &engine() {
    static AudioEngine instance;
    return instance;
}

std::string toString(JNIEnv *env, jstring value) {
    if (value == nullptr) return {};
    const char *chars = env->GetStringUTFChars(value, nullptr);
    std::string result(chars != nullptr ? chars : "");
    if (chars != nullptr) env->ReleaseStringUTFChars(value, chars);
    return result;
}

}

extern "C" {

JNIEXPORT jint JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_open(JNIEnv *, jobject, jint sampleRate, jint inputDeviceId,
                                                     jint outputDeviceId, jint inputPreset, jboolean exclusive) {
    EngineConfig config;
    config.sampleRate = sampleRate;
    config.inputDeviceId = inputDeviceId;
    config.outputDeviceId = outputDeviceId;
    config.inputPreset = inputPreset;
    config.exclusive = exclusive == JNI_TRUE;
    return engine().open(config);
}

JNIEXPORT void JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_close(JNIEnv *, jobject) {
    engine().close();
}

JNIEXPORT void JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_play(JNIEnv *, jobject, jlong fromFrame) {
    engine().play(fromFrame);
}

JNIEXPORT void JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_stop(JNIEnv *, jobject) {
    engine().stop();
}

JNIEXPORT jboolean JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_beginRecording(JNIEnv *env, jobject, jstring path, jlong fromFrame,
                                                               jlong countInFrames) {
    return engine().beginRecording(toString(env, path), fromFrame, countInFrames) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jdoubleArray JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_finishRecording(JNIEnv *env, jobject) {
    const RecordingResult r = engine().finishRecording();
    const jdouble values[7] = {
            r.valid ? 1.0 : 0.0,
            static_cast<jdouble>(r.startFrame),
            static_cast<jdouble>(r.lengthFrames),
            r.timestampBased ? 1.0 : 0.0,
            static_cast<jdouble>(r.overruns),
            static_cast<jdouble>(r.estimateCount),
            r.spreadFrames
    };
    jdoubleArray array = env->NewDoubleArray(7);
    env->SetDoubleArrayRegion(array, 0, 7, values);
    return array;
}

JNIEXPORT jboolean JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_recordingPending(JNIEnv *, jobject) {
    return engine().recordingPending() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_addTrack(JNIEnv *env, jobject, jint id, jstring path,
                                                         jlong startFrame) {
    return engine().addTrack(id, toString(env, path), startFrame) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_removeTrack(JNIEnv *, jobject, jint id) {
    engine().removeTrack(id);
}

JNIEXPORT void JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_clearTracks(JNIEnv *, jobject) {
    engine().clearTracks();
}

JNIEXPORT void JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_setTrackParams(JNIEnv *, jobject, jint id, jfloat gain, jfloat pan,
                                                               jboolean mute, jboolean solo, jfloat send) {
    engine().setTrackParams(id, gain, pan, mute == JNI_TRUE, solo == JNI_TRUE, send);
}

JNIEXPORT void JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_setReverb(JNIEnv *, jobject, jint type, jfloat returnLevel) {
    engine().setReverb(type, returnLevel);
}

JNIEXPORT jdoubleArray JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_exportMix(JNIEnv *env, jobject, jstring mixPath, jstring mix16Path,
                                                          jlong startFrame, jlong endFrame, jfloat targetLufs,
                                                          jfloat ceilingDbtp, jintArray stemIds, jobjectArray stemPaths) {
    ExportRequest request;
    request.mixPath = toString(env, mixPath);
    request.mix16Path = toString(env, mix16Path);
    request.startFrame = startFrame;
    request.endFrame = endFrame;
    request.targetLufs = targetLufs;
    request.ceilingDbtp = ceilingDbtp;
    const jsize stems = stemIds != nullptr ? env->GetArrayLength(stemIds) : 0;
    if (stems > 0) {
        request.stemIds.resize(static_cast<size_t>(stems));
        env->GetIntArrayRegion(stemIds, 0, stems, reinterpret_cast<jint *>(request.stemIds.data()));
        for (jsize i = 0; i < stems; ++i) {
            auto element = static_cast<jstring>(env->GetObjectArrayElement(stemPaths, i));
            request.stemPaths.push_back(toString(env, element));
            env->DeleteLocalRef(element);
        }
    }
    const ExportResult r = engine().exportMix(request);
    const jdouble values[7] = {
            r.ok ? 1.0 : 0.0,
            r.loudnessBefore,
            r.loudnessAfter,
            r.truePeakAfter,
            r.gainDb,
            r.maxReductionDb,
            static_cast<jdouble>(r.frames)
    };
    jdoubleArray array = env->NewDoubleArray(7);
    env->SetDoubleArrayRegion(array, 0, 7, values);
    return array;
}

JNIEXPORT void JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_setTrackStart(JNIEnv *, jobject, jint id, jlong startFrame) {
    engine().setTrackStart(id, startFrame);
}

JNIEXPORT void JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_setTrackEdit(JNIEnv *, jobject, jint id, jlong trimStart, jlong trimEnd,
                                                             jlong fadeIn, jlong fadeOut) {
    engine().setTrackEdit(id, trimStart, trimEnd, fadeIn, fadeOut);
}

JNIEXPORT void JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_setLoop(JNIEnv *, jobject, jboolean enabled, jlong start, jlong end) {
    engine().setLoop(enabled == JNI_TRUE, start, end);
}

JNIEXPORT jfloatArray JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_trackPeaks(JNIEnv *env, jobject, jint id, jint buckets) {
    const std::vector<float> peaks = engine().trackPeaks(id, buckets);
    jfloatArray array = env->NewFloatArray(static_cast<jsize>(peaks.size()));
    if (!peaks.empty()) env->SetFloatArrayRegion(array, 0, static_cast<jsize>(peaks.size()), peaks.data());
    return array;
}

JNIEXPORT jlong JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_trackLength(JNIEnv *, jobject, jint id) {
    return engine().trackLength(id);
}

JNIEXPORT void JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_setMetronome(JNIEnv *, jobject, jboolean enabled, jfloat bpm,
                                                             jint beatsPerBar, jfloat gain) {
    engine().setMetronome(enabled == JNI_TRUE, bpm, beatsPerBar, gain);
}

JNIEXPORT void JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_setMasterGain(JNIEnv *, jobject, jfloat gain) {
    engine().setMasterGain(gain);
}

JNIEXPORT jlong JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_position(JNIEnv *, jobject) {
    return engine().position();
}

JNIEXPORT jint JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_transport(JNIEnv *, jobject) {
    return engine().transport();
}

JNIEXPORT jfloat JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_consumeInputPeak(JNIEnv *, jobject) {
    return engine().consumeInputPeak();
}

JNIEXPORT jfloat JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_consumeOutputPeak(JNIEnv *, jobject) {
    return engine().consumeOutputPeak();
}

JNIEXPORT jint JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_restartCount(JNIEnv *, jobject) {
    return engine().restartCount();
}

JNIEXPORT jintArray JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_streamInfo(JNIEnv *env, jobject) {
    const std::vector<int32_t> info = engine().streamInfo();
    jintArray array = env->NewIntArray(static_cast<jsize>(info.size()));
    env->SetIntArrayRegion(array, 0, static_cast<jsize>(info.size()), reinterpret_cast<const jint *>(info.data()));
    return array;
}

JNIEXPORT jdoubleArray JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_latencyInfo(JNIEnv *env, jobject) {
    const std::vector<double> info = engine().latencyInfo();
    jdoubleArray array = env->NewDoubleArray(static_cast<jsize>(info.size()));
    env->SetDoubleArrayRegion(array, 0, static_cast<jsize>(info.size()), info.data());
    return array;
}

JNIEXPORT jfloatArray JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_processTake(JNIEnv *env, jobject, jstring inputPath, jstring outputPath,
                                                            jfloatArray parameters) {
    constexpr jsize kResultSize = 12;
    jfloatArray result = env->NewFloatArray(kResultSize);
    float values[kResultSize] = {0.0f, -120.0f, -120.0f, -120.0f, 0.0f, 0.0f, -120.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f};
    const jsize count = env->GetArrayLength(parameters);
    std::vector<float> p(static_cast<size_t>(count));
    env->GetFloatArrayRegion(parameters, 0, count, p.data());
    auto at = [&](size_t i, float fallback) { return i < p.size() ? p[i] : fallback; };

    WavData data;
    if (readWavMono(toString(env, inputPath), data)) {
        ProcessingParams params;
        params.sampleRate = data.sampleRate;
        params.highPassHz = at(0, params.highPassHz);
        params.noiseReduction = at(1, 1.0f) >= 0.5f;
        params.noiseAmountDb = at(2, params.noiseAmountDb);
        params.noiseSensitivityDb = at(3, params.noiseSensitivityDb);
        params.eqLowDb = at(4, params.eqLowDb);
        params.eqMudDb = at(5, params.eqMudDb);
        params.eqBoxDb = at(6, params.eqBoxDb);
        params.eqAttackDb = at(7, params.eqAttackDb);
        params.eqAirDb = at(8, params.eqAirDb);
        params.compression = at(9, params.compression);
        params.normalize = at(10, 1.0f) >= 0.5f;
        params.prerollFrames = static_cast<int64_t>(at(11, 0.0f));
        params.estimator = static_cast<int32_t>(std::lround(at(12, -1.0f)));
        params.targetLufs = at(13, params.targetLufs);
        params.matchAmount = at(14, 0.0f);
        params.dereverbAmount = at(15, 0.0f);
        params.silenceRangeDb = at(16, 0.0f);
        const size_t curveCount = static_cast<size_t>(std::max(0.0f, at(17, 0.0f)));
        if (curveCount > 0 && p.size() >= 18 + curveCount) {
            params.matchTarget.assign(p.begin() + 18, p.begin() + 18 + static_cast<std::ptrdiff_t>(curveCount));
        }
        std::vector<float> processed;
        const ProcessingStats stats = processTrack(data.samples, processed, params);
        WavWriter writer;
        const bool written = stats.ok && writer.open(toString(env, outputPath), data.sampleRate) &&
                             writer.write(processed.data(), processed.size()) && writer.close();
        values[0] = written ? 1.0f : 0.0f;
        values[1] = stats.noiseBeforeDb;
        values[2] = stats.noiseAfterDb;
        values[3] = stats.peakDb;
        values[4] = stats.gainDb;
        values[5] = stats.profileFromPreroll ? 1.0f : 0.0f;
        values[6] = stats.loudnessLufs;
        values[7] = stats.adaptiveNoise ? 1.0f : 0.0f;
        values[8] = stats.matchApplied ? 1.0f : 0.0f;
        values[9] = stats.matchBoostDb;
        values[10] = stats.matchCutDb;
        values[11] = stats.dereverbDb;
    }
    env->SetFloatArrayRegion(result, 0, kResultSize, values);
    return result;
}

JNIEXPORT jfloatArray JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_analyzeReference(JNIEnv *env, jobject, jfloatArray samples,
                                                                 jint sampleRate) {
    const jsize count = env->GetArrayLength(samples);
    std::vector<float> data(static_cast<size_t>(count));
    env->GetFloatArrayRegion(samples, 0, count, data.data());
    const MatchEq::Profile profile = MatchEq::analyze(data.data(), data.size(), sampleRate);
    if (!profile.valid) return env->NewFloatArray(0);
    const jsize size = static_cast<jsize>(profile.signalDb.size());
    jfloatArray result = env->NewFloatArray(size);
    env->SetFloatArrayRegion(result, 0, size, profile.signalDb.data());
    return result;
}

JNIEXPORT jlongArray JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_punchComposite(JNIEnv *env, jobject, jstring basePath, jlong baseStart,
                                                               jstring insertPath, jlong insertStart, jlong from, jlong to,
                                                               jlong fadeFrames, jstring outPath) {
    const PunchResult r = punchComposite(toString(env, basePath), baseStart, toString(env, insertPath), insertStart, from, to,
                                         fadeFrames, toString(env, outPath));
    const jlong values[3] = {r.ok ? 1 : 0, r.startFrame, r.lengthFrames};
    jlongArray result = env->NewLongArray(3);
    env->SetLongArrayRegion(result, 0, 3, values);
    return result;
}

JNIEXPORT jfloatArray JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_tunerReading(JNIEnv *env, jobject) {
    const PitchReading r = engine().tunerReading();
    const float values[6] = {r.valid ? 1.0f : 0.0f, r.frequency, r.clarity, r.levelDb, r.onsetAgeMs, r.precise ? 1.0f : 0.0f};
    jfloatArray result = env->NewFloatArray(6);
    env->SetFloatArrayRegion(result, 0, 6, values);
    return result;
}

JNIEXPORT void JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_setReferenceTone(JNIEnv *, jobject, jboolean enabled, jfloat frequency) {
    engine().setReferenceTone(enabled == JNI_TRUE, frequency);
}

JNIEXPORT jlongArray JNICALL
Java_com_darmix_darmixstudio_audio_NativeEngine_detectActivity(JNIEnv *env, jobject, jstring path) {
    jlong values[3] = {0, 0, 0};
    WavData data;
    if (readWavMono(toString(env, path), data)) {
        const ActivityRange range = detectActivity(data.samples, data.sampleRate);
        values[0] = range.found ? 1 : 0;
        values[1] = range.start;
        values[2] = range.end;
    }
    jlongArray result = env->NewLongArray(3);
    env->SetLongArrayRegion(result, 0, 3, values);
    return result;
}

}
