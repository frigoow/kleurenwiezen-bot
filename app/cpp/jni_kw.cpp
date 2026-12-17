// JNI bridge for com.cardtable.kw.jvm.KwNative: maps kw_api.h to static JNI methods.
#include "kw_api.h"

#include <jni.h>

#include <cstdint>
#include <string>
#include <vector>

namespace {

std::string jstr(JNIEnv* env, jstring s) {
    if (!s) return {};
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out(c ? c : "");
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

template <typename F>
jstring textResult(JNIEnv* env, F call) {
    const int n = call(nullptr, 0);
    if (n < 0) return nullptr;
    std::vector<char> buf(std::size_t(n) + 1);
    call(buf.data(), n + 1);
    return env->NewStringUTF(buf.data());
}

KwSession* sess(jlong h) { return reinterpret_cast<KwSession*>(h); }

}  // namespace

#define KW_JNI(ret, name) extern "C" JNIEXPORT ret JNICALL Java_com_cardtable_kw_jvm_KwNative_##name

KW_JNI(jstring, lastError)(JNIEnv* env, jclass) { return env->NewStringUTF(kw_last_error()); }

KW_JNI(jint, modelsLoad)(JNIEnv* env, jclass, jstring dir) { return kw_models_load(jstr(env, dir).c_str()); }

KW_JNI(jstring, modelsInfo)(JNIEnv* env, jclass) {
    return textResult(env, [](char* b, int c) { return kw_models_info(b, c); });
}

KW_JNI(jlong, create)(JNIEnv*, jclass, jlong seed, jint num_deals) {
    return reinterpret_cast<jlong>(kw_new(std::uint64_t(seed), int(num_deals)));
}

KW_JNI(jlong, copy)(JNIEnv*, jclass, jlong h) { return reinterpret_cast<jlong>(kw_clone(sess(h))); }

KW_JNI(void, free)(JNIEnv*, jclass, jlong h) { kw_free(sess(h)); }

KW_JNI(jint, nextDeal)(JNIEnv*, jclass, jlong h) { return kw_next_deal(sess(h)); }

KW_JNI(jstring, view)(JNIEnv* env, jclass, jlong h, jint seat) {
    return textResult(env, [&](char* b, int c) { return kw_view(sess(h), int(seat), b, c); });
}

KW_JNI(jlong, hand)(JNIEnv*, jclass, jlong h, jint seat) {
    int64_t mask = 0;
    return kw_hand(sess(h), int(seat), &mask) < 0 ? -1 : jlong(mask);
}

KW_JNI(jint, apply)(JNIEnv*, jclass, jlong h, jint seat, jint action) {
    return kw_apply(sess(h), int(seat), int(action));
}

KW_JNI(jint, botAction)(JNIEnv*, jclass, jlong h, jint seat, jint level, jlong seed) {
    int action = -1;
    return kw_bot_action(sess(h), int(seat), int(level), std::uint64_t(seed), &action) < 0 ? -1 : action;
}

// [action0, value0, action1, value1, ..., pick], or null on error.
KW_JNI(jdoubleArray, hint)(JNIEnv* env, jclass, jlong h, jint seat, jint level, jlong seed) {
    int actions[64];
    double values[64];
    int pick = -1;
    const int n = kw_hint(sess(h), int(seat), int(level), std::uint64_t(seed), actions, values, 64, &pick);
    if (n < 0) return nullptr;
    std::vector<double> out;
    out.reserve(std::size_t(n) * 2 + 1);
    for (int i = 0; i < n; ++i) {
        out.push_back(actions[i]);
        out.push_back(values[i]);
    }
    out.push_back(pick);
    jdoubleArray arr = env->NewDoubleArray(jsize(out.size()));
    env->SetDoubleArrayRegion(arr, 0, jsize(out.size()), out.data());
    return arr;
}

KW_JNI(jstring, save)(JNIEnv* env, jclass, jlong h) {
    return textResult(env, [&](char* b, int c) { return kw_save(sess(h), b, c); });
}

KW_JNI(jlong, load)(JNIEnv* env, jclass, jstring s) {
    return reinterpret_cast<jlong>(kw_load(jstr(env, s).c_str()));
}
