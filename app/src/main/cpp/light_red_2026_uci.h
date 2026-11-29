// ---------------------------------------------------------------------------
//  LightRed 2026 - vrstva UCI
//
//  Zamerne bez jakehokoli vstupu a vystupu: prikaz jde dovnitr jako retezec,
//  odpovedi vypadnou jako seznam radku. Pouzije ji konzolova aplikace
//  (tools/lightred2026/uci_main.cpp) i most do Androidu
//  (light_red_2026_jni_bridge.cpp).
//
//  Vlastni opis podle red_max_uci.h (tvar UciEngine, PrubeznyStav
//  s atomiky, info_radky_, zastav_, skoncit_), ne spolecna abstrakce.
//  Jadro je totez jako u Light Redu, proto se pro SAN a deleni radku vola
//  lightred::tahy_se_zapisem a lightred::rozdel z uci.h; uci.cpp Light Redu
//  se nemeni.
//
//  Nad ramec UCI zna ctyri prikazy navic pro UI (jako Light Red):
//      legalmoves          seznam legalnich tahu v aktualni pozici
//      sanmoves            totez i se zapisem v SAN, jako <uci>:<san>
//      applymove <tah>     zahraje tah a prepne stranu
//      d                   FEN a stav (normalni / mat / pat / remiza50)
//
//  Vystup je ciste ASCII.
// ---------------------------------------------------------------------------

#pragma once

#include "light_red_core.h"
#include "light_red_2026_search.h"

#include <atomic>
#include <condition_variable>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

namespace lightred2026 {

// Snimek beziciho hledani. Cte se z JINEHO vlakna nez to, ktere hleda,
// proto same atomiky a zadny zamek - UI vlakno se nesmi zablokovat.
class PrubeznyStav {
public:
    void vynuluj();
    void zapis(const PrubeznyVysledek& p);
    // "depth 5 score cp 12 nodes 13314 pv e2e4", nebo prazdne, kdyz nic nebezelo
    std::string text() const;

private:
    std::atomic<int>       hloubka_{0};
    std::atomic<int>       skore_{0};
    std::atomic<long long> uzlu_{0};
    std::atomic<unsigned>  tah_{0};       // zabalene z_pole, na_pole, promena
};

class UciEngine {
public:
    // Nevyhazuje: tabulka se alokuje bez vyjimek (viz alokuj_tabulku).
    UciEngine();

    // Zpracuje jeden prikazovy radek a vrati radky odpovedi.
    std::vector<std::string> prikaz(const std::string& radek);

    // Nastavi priznak preruseni. Volatelne z jineho vlakna nez prikaz().
    // Zamek mostu JNI nebere a brat nesmi - hledani ho v tu chvili drzi.
    // Bere jen vlastni kratky zamek cekani_zamek_ (L8), ktery nikdo nedrzi
    // dele nez po dobu zapisu priznaku nebo testu podminky.
    void zastav_hledani();

    bool ma_skoncit() const { return skoncit_; }

    // Prubeh beziciho hledani. Bez zamku, volatelne z jineho vlakna.
    const PrubeznyStav& prubeh() const { return prubeh_; }

    const lightred::Pozice& aktualni_pozice() const { return pozice_; }

    // Skutecna velikost hash tabulky v MB (0 = hleda se bez tabulky).
    int velikost_tabulky_mb() const { return tabulka_mb_; }

private:
    void nova_hra();
    bool nastav_pozici(const std::vector<std::string>& slova, size_t od);
    bool najdi_tah(const std::string& zapis, lightred::Tah& ven) const;
    void zahraj_a_prepni(const lightred::Tah& t);
    void zapamatuj_pozici();
    // Alokuje tabulku 'mb' MB; pri neuspechu polovicni az do 1 MB. Vraci
    // true, kdyz se nejaka velikost podarila. Nevyhazuje.
    bool alokuj_tabulku(int mb);
    std::vector<std::string> proved_go(const std::vector<std::string>& slova);
    std::vector<std::string> nastav_volbu(const std::vector<std::string>& slova);

    static void hlaseni_trampolina(void* kontext, const PrubeznyVysledek& p);

    PrubeznyStav             prubeh_{};
    std::vector<std::string> info_radky_{};
    // Hlaseni ("info string ..."), ktera vznikla mimo prikaz (konstruktor),
    // vypisou se na zacatku odpovedi na pristi prikaz.
    std::vector<std::string> cekajici_{};
    lightred::Pozice         pozice_{};
    int                      max_hloubka_ = 6;    // volba Depth

    // Hash tabulka prezije mezi tahy; ucinewgame ji vymaze, setoption Hash
    // prealokuje. nullptr = hleda se bez tabulky.
    std::unique_ptr<HashTabulka> tabulka_{};
    int                          tabulka_mb_ = 0;

    // Klice pozic ODEHRANE PARTIE od vychozi pozice / FEN po aktualni
    // (posledni = aktualni). Hledani dostane vsechny krome posledniho.
    std::vector<uint64_t>    historie_{};
    std::atomic<bool>        zastav_{false};
    // Krok L8: "go infinite" ceka po konci hledani na stop (UCI: bestmove
    // az po stop). Ceka se na podminkove promenne, ne ve smycce; zastav_
    // se nastavuje pod cekani_zamek_, aby se probuzeni neztratilo.
    std::mutex               cekani_zamek_{};
    std::condition_variable  cekani_cv_{};
    bool                     skoncit_ = false;
};

// Vychozi velikost tabulky (MB), meze volby Hash a Depth.
constexpr int HASH_VYCHOZI_MB = 16;
constexpr int HASH_MIN_MB = 1;
constexpr int HASH_MAX_MB = 256;
constexpr int HLOUBKA_VYCHOZI = 6;
constexpr int HLOUBKA_MAX = MAX_PULTAHU - 1;   // 63

// Skore do zapisu UCI: |v| <= HRANICE_MATU -> "score cp v", jinak
// "score mate N", N = (MAT - |v| + 1) / 2 se znamenkem v.
std::string skore_do_uci(int hodnota);

// Rozpocet casu na jeden tah z wtime/btime (vlastni opis z red_max_uci).
int rozpocitej_cas(int zbyva_ms, int prirustek_ms, int tahu_do_kontroly);

}  // namespace lightred2026
