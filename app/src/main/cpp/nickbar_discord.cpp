// Ponte entre o Kotlin (DiscordPresence.kt) e o Discord Social SDK.
#include <jni.h>
#include <android/log.h>
#include <cstdint>
#include <memory>
#include <string>

#define DISCORDPP_IMPLEMENTATION  // só pode aparecer em UM arquivo
#include "discordpp.h"

#define TAG "NickBarDiscord"

static std::shared_ptr<discordpp::Client> g_client;

static std::string toStd(JNIEnv *env, jstring s) {
    if (!s) return "";
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string out(c ? c : "");
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

extern "C" {

JNIEXPORT void JNICALL
Java_com_example_nickbar_DiscordPresence_nativeInit(JNIEnv *, jobject, jlong appId) {
    if (g_client) return;
    g_client = std::make_shared<discordpp::Client>();
    g_client->SetApplicationId(static_cast<uint64_t>(appId));
    __android_log_print(ANDROID_LOG_INFO, TAG, "cliente Discord criado");
}

JNIEXPORT void JNICALL
Java_com_example_nickbar_DiscordPresence_nativeShutdown(JNIEnv *, jobject) {
    if (g_client) {
        g_client->ClearRichPresence();   // pede pro Discord apagar a presença
        discordpp::RunCallbacks(); // processa a solicitação de limpeza
        // Mantém o cliente vivo para permitir entrega assíncrona da limpeza.
        __android_log_print(ANDROID_LOG_INFO, TAG, "presença removida");
    }
}

JNIEXPORT void JNICALL
Java_com_example_nickbar_DiscordPresence_nativeRunCallbacks(JNIEnv *, jobject) {
    discordpp::RunCallbacks();
}

JNIEXPORT void JNICALL
Java_com_example_nickbar_DiscordPresence_nativeUpdate(
        JNIEnv *env, jobject, jstring title, jstring state, jlong startSec, jlong endSec,
        jstring imageText) {
    if (!g_client) return;

    discordpp::Activity activity;
    activity.SetType(discordpp::ActivityTypes::Listening);  // "Ouvindo NickBar"
    activity.SetName("NickBar");
    activity.SetDetails(toStd(env, title));
    activity.SetState(toStd(env, state));

    if (startSec > 0) {
        discordpp::ActivityTimestamps ts;
        ts.SetStart(static_cast<uint64_t>(startSec));
        if (endSec > 0) ts.SetEnd(static_cast<uint64_t>(endSec));  // com fim = barra de progresso
        activity.SetTimestamps(ts);
    }

    // Sem uma imagem personalizada, o Discord exibe o ícone do aplicativo.
    std::string middleText = toStd(env, imageText);
    if (!middleText.empty()) {
        discordpp::ActivityAssets assets;
        assets.SetLargeText(middleText);
        activity.SetAssets(assets);
    }

    g_client->UpdateRichPresence(activity, [](discordpp::ClientResult result) {
        if (!result.Successful()) {
            __android_log_print(ANDROID_LOG_WARN, TAG, "falha ao atualizar a presença: %s", result.ToString().c_str());
        }
    });
}

}  // extern "C"
