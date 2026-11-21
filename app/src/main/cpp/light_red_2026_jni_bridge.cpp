// ---------------------------------------------------------------------------
//  LightRed 2026 - most JNI
//
//  Protějšek třídy cz.redcry.chess.engine.LightRed2026Bridge.
//
//  Opis red_max_jni_bridge.cpp s jiným motorem a jinými jmény symbolů
//  (krok L6/A). Jediný rozdíl: nativeNew je v try/catch a při selhání
//  vrátí 0 - Kotlin pak vyhodí výjimku a ViewModel to obslouží jako
//  selhání motoru.
//
//  Původní text vzoru:
//  Opis jni_bridge.cpp (Light Red) s jiným motorem a jinými jmény symbolů.
//  Sdílené jsou jen mechanické pomůcky v jni_util.h; držák instance, zámek
//  a odchytávání výjimek zůstávají u každého motoru vlastní, protože jméno
//  javové třídy je zadrátované do jména exportovaného symbolu a společný most
//  tudíž ani udělat nejde.
//
//  Rozhraní je záměrně úzké: jedna metoda posílá dovnitř textový příkaz UCI
//  a dostává zpátky odpovědi. Vedle ní stojí tenké obálky pro to, co UI
//  potřebuje často (legalMoves, applyMove, fen), a nativeStop s
//  nativeSearchInfo, které se jako jediné volají z jiného vlákna.
//
//  Na co si dát pozor a co je tu ohlídané:
//   - každé GetStringUTFChars je spárované s ReleaseStringUTFChars,
//     i na chybových cestách (RAII třída jniutil::Retezec)
//   - veškerý výstup je čisté ASCII, takže se modifikované UTF-8 neuplatní
//   - nativeCommand je pod zámkem, nativeStop a nativeSearchInfo pod ním
//     být nesmí, jinak by se UI vlákno zablokovalo na běžícím hledání
//   - žádná výjimka nepřeleze hranici JNI; obě catch větve jsou schválně
// ---------------------------------------------------------------------------

#include <jni.h>

#include <mutex>
#include <new>
#include <string>

#include "jni_util.h"
#include "light_red_2026_uci.h"

namespace {

struct Instance {
    lightred2026::UciEngine engine;
    std::mutex        zamek;      // serializuje nativeCommand
};

inline Instance* z_handle(jlong h) {
    return reinterpret_cast<Instance*>(static_cast<intptr_t>(h));
}

// provede příkaz pod zámkem a odchytí případnou výjimku
std::string proved(Instance* inst, const std::string& prikaz) {
    if (!inst) return "info string neplatny handle";
    try {
        std::lock_guard<std::mutex> zamek(inst->zamek);
        return jniutil::spoj(inst->engine.prikaz(prikaz));
    } catch (const std::exception& e) {
        return std::string("info string vyjimka: ") + e.what();
    } catch (...) {
        return "info string neznama vyjimka";
    }
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_cz_redcry_chess_engine_LightRed2026Bridge_nativeNew(JNIEnv*, jclass) {
    // Konstruktor UciEngine nevyhazuje (tabulku alokuje bez vyjimek), ale
    // zadna vyjimka hranici JNI prelezt nesmi; pri selhani 0.
    try {
        Instance* inst = new (std::nothrow) Instance();
        return static_cast<jlong>(reinterpret_cast<intptr_t>(inst));
    } catch (...) {
        return 0;
    }
}

JNIEXPORT void JNICALL
Java_cz_redcry_chess_engine_LightRed2026Bridge_nativeDelete(JNIEnv*, jclass, jlong handle) {
    delete z_handle(handle);
}

JNIEXPORT jstring JNICALL
Java_cz_redcry_chess_engine_LightRed2026Bridge_nativeCommand(JNIEnv* env, jclass,
                                                       jlong handle, jstring prikaz) {
    jniutil::Retezec vstup(env, prikaz);
    if (!vstup.platny()) return jniutil::na_jstring(env, "info string prazdny prikaz");
    return jniutil::na_jstring(env, proved(z_handle(handle), vstup.text()));
}

// Jediná metoda volaná z jiného vlákna než nativeCommand. Zámek nebere
// schválně: hledání zrovna běží a drží ho.
JNIEXPORT void JNICALL
Java_cz_redcry_chess_engine_LightRed2026Bridge_nativeStop(JNIEnv*, jclass, jlong handle) {
    Instance* inst = z_handle(handle);
    if (inst) inst->engine.zastav_hledani();
}

// Průběh běžícího hledání. Stejně jako nativeStop NEBERE zámek: čte se
// z UI vlákna, zatímco hledání drží zámek a počítá.
JNIEXPORT jstring JNICALL
Java_cz_redcry_chess_engine_LightRed2026Bridge_nativeSearchInfo(JNIEnv* env, jclass,
                                                          jlong handle) {
    Instance* inst = z_handle(handle);
    if (!inst) return jniutil::na_jstring(env, "");
    return jniutil::na_jstring(env, inst->engine.prubeh().text());
}

// --- tenké obálky nad tím, co UI potřebuje často ---------------------------

JNIEXPORT jstring JNICALL
Java_cz_redcry_chess_engine_LightRed2026Bridge_nativeLegalMoves(JNIEnv* env, jclass,
                                                          jlong handle) {
    return jniutil::na_jstring(env, proved(z_handle(handle), "legalmoves"));
}

JNIEXPORT jboolean JNICALL
Java_cz_redcry_chess_engine_LightRed2026Bridge_nativeApplyMove(JNIEnv* env, jclass,
                                                         jlong handle, jstring tah) {
    jniutil::Retezec vstup(env, tah);
    if (!vstup.platny()) return JNI_FALSE;
    const std::string odpoved = proved(z_handle(handle), "applymove " + vstup.text());
    return odpoved == "ok" ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_cz_redcry_chess_engine_LightRed2026Bridge_nativeFen(JNIEnv* env, jclass, jlong handle) {
    const std::string odpoved = proved(z_handle(handle), "d");
    const size_t konec = odpoved.find('\n');
    return jniutil::na_jstring(env, konec == std::string::npos ? odpoved
                                                               : odpoved.substr(0, konec));
}

}  // extern "C"
