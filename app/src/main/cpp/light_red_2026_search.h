// ---------------------------------------------------------------------------
//  LightRed 2026 - vrstva hledani
//
//  Vlastni motor uzivatele nad jadrem LightRedu. Jadro (light_red_core) se
//  nemeni, puvodni hledani LightRedu (light_red_search) taky ne - tohle je
//  samostatna vrstva vedle nej.
//
//  Krok L1 (kostra): negamax s alfa-beta (fail-soft), razeni tahu
//  (tah hlavni varianty, MVV/LVA, dva killer tahy na pultah), hlavni varianta
//  v trojuhelnikove tabulce a iterativni prohlubovani.
//  Krok L2: hledani klidu (braní a promeny se stand pat), PVS ve vsech
//  uzlech vcetne korene, aspiracni okno v koreni od hloubky 2 a prodlouzeni
//  pri sachu.
//  Krok L3: 64bitove Zobristovy klice (pocitane prirustkove), hash tabulka,
//  opakovani pozice (na ceste od korene i v partii pred korenem) a pravidlo
//  50 tahu.
//  Krok L4: nulovy tah (R = 2, od hloubky 7 R = 3).
//  Hodnoty jsou cela cisla v setinach pesce z pohledu strany na tahu.
//
//  Rozhrani je stavene stejne jako light_red_search.h, aby na nej v kroku L6
//  slo napojit UCI.
// ---------------------------------------------------------------------------

#pragma once

#include "light_red_core.h"

#include <atomic>
#include <cstddef>
#include <cstdint>
#include <vector>

namespace lightred2026 {

// ---------------------------------------------------------------------------
//  Zobristovy klice
// ---------------------------------------------------------------------------

// Klic pozice pocitany od nuly: figura x barva x pole, strana na tahu,
// kazde ze 4 prav rosady a sloupec en passant. Sloupec en passant se
// zapocita jen tehdy, kdyz strana na tahu ma pesce, ktery muze brat
// mimochodem (pseudolegalne, stejna podminka jako generator jadra); jinak by
// dve stejne pozice mely ruzne klice. Pro testy a pro historii partie (L6).
uint64_t zobrist_klic(const lightred::Pozice& p);

// Prirustkovy klic ditete z klice rodice. 'dite' je 'rodic' po zahrani tahu
// 't' jadrovou zahraj_tah S PREPNUTOU stranou na tahu (tak, jak ho dela
// hledani). Pouziva ho hledani; v hlavicce kvuli testu (e).
uint64_t zobrist_po_tahu(const lightred::Pozice& rodic, const lightred::Pozice& dite,
                         const lightred::Tah& t, uint64_t klic_rodice);

// Prirustkovy klic po nulovem tahu: 'dite' je kopie 'rodic' s prepnutou
// stranou na tahu a en_passant = {0, 0}. Meni se strana na tahu a sloupec
// en passant. V hlavicce kvuli testu (n1).
uint64_t zobrist_po_nulovem_tahu(const lightred::Pozice& rodic,
                                 const lightred::Pozice& dite, uint64_t klic_rodice);

// ---------------------------------------------------------------------------
//  Hash tabulka
// ---------------------------------------------------------------------------

enum DruhMeze : uint8_t { PRAZDNY = 0, PRESNA, DOLNI, HORNI };

// Jeden zaznam. Zapisuje se vzdy cely najednou (jedno prirazeni struktury).
struct ZaznamHash {
    uint64_t klic = 0;       // cely klic pozice
    uint16_t tah = 0;        // zabaleny tah, 0 = zadny
    int16_t  hodnota = 0;    // maty vztazene k uzlu (ne ke koreni)
    int8_t   hloubka = 0;
    uint8_t  druh = PRAZDNY;
};

// Tabulku vlastni volajici a prezije mezi volanimi hledej().
class HashTabulka {
public:
    // Pocet zaznamu je nejvetsi mocnina dvou, ktera se vejde do 'megabajtu' MB
    // (aspon 1 zaznam).
    explicit HashTabulka(int megabajtu);
    HashTabulka(const HashTabulka&) = delete;
    HashTabulka& operator=(const HashTabulka&) = delete;

    void vymaz();
    std::size_t pocet_zaznamu() const { return zaznamy_.size(); }
    ZaznamHash& slot(uint64_t klic) { return zaznamy_[klic & maska_]; }

private:
    std::vector<ZaznamHash> zaznamy_;
    uint64_t maska_ = 0;
};

// Hodnota matu v koreni. Mat za n pultahu od korene ma hodnotu MAT - n.
constexpr int MAT = 30000;
// Vetsi nez jakakoli dosazitelna hodnota - pocatecni okno.
constexpr int NEKONECNO = 32000;
// Hodnoty nad touto hranici (a pod jeji zapornou hodnotou) jsou maty.
constexpr int HRANICE_MATU = MAT - 100;

// Matova hodnota do tabulky vztazena k uzlu (+- ply), pri cteni zpet ke
// koreni (ROZBOR-REDMAX.md par. 3.7). V hlavicce kvuli testu (n2).
inline int do_tabulky(int h, int ply) {
    if (h > HRANICE_MATU)  return h + ply;
    if (h < -HRANICE_MATU) return h - ply;
    return h;
}
inline int z_tabulky(int h, int ply) {
    if (h > HRANICE_MATU)  return h - ply;
    if (h < -HRANICE_MATU) return h + ply;
    return h;
}
// Nejvic pultahu hlavni varianty i nejvetsi hloubka hledani.
constexpr int MAX_PULTAHU = 64;

// Prubezny vysledek jedne dokoncene hloubky. Ohlasuje se na tom vlakne,
// ktere zavolalo hledej(), jeste nez hledani skonci.
struct PrubeznyVysledek {
    int            hloubka = 0;
    int            hodnota = 0;
    uint64_t       uzlu = 0;
    lightred::Tah  nejlepsi_tah{};
    bool           tah_nalezen = false;
    lightred::Tah  varianta[MAX_PULTAHU]{};
    int            delka_varianty = 0;
};

using HlaseniFn = void (*)(void* kontext, const PrubeznyVysledek&);

struct NastaveniHledani {
    // Posledni hloubka iterativniho prohlubovani (1..MAX_PULTAHU-1).
    int max_hloubka = 6;

    // Casovy strop v milisekundach; 0 = bez omezeni.
    int cas_ms = 0;

    // Priznak, kterym jde hledani prerusit z jineho vlakna.
    const std::atomic<bool>* zastav = nullptr;

    // Vola se po kazde DOKONCENE hloubce.
    HlaseniFn hlaseni = nullptr;
    void*     hlaseni_kontext = nullptr;

    // Klice pozic partie PRED korenem (bez korene), nejstarsi prvni.
    // Pozice, ktera se v nich vyskytuje aspon dvakrat, je ve stromu remiza.
    const uint64_t* historie = nullptr;
    int             delka_historie = 0;

    // Hash tabulka; nullptr = hledani bez tabulky.
    HashTabulka* tabulka = nullptr;

    // Nulovy tah (krok L4). Vypina se JEN v testech (srovnani s referenci,
    // ktera nulovy tah nezna); aplikace ho nemeni.
    bool nulovy_tah = true;
};

struct VysledekHledani {
    lightred::Tah    nejlepsi_tah{};
    bool             tah_nalezen = false;
    int              hodnota = 0;
    lightred::Prubeh stav = lightred::NORMALNI;   // MAT / PAT / NORMALNI v koreni
    uint64_t         uzlu = 0;                    // vsech kol vcetne nedokonceneho
    double           sekundy = 0.0;
    bool             preruseno = false;           // dosel cas nebo prisel stop
    int              dosazena_hloubka = 0;        // posledni dokoncena hloubka
    lightred::Tah    varianta[MAX_PULTAHU]{};
    int              delka_varianty = 0;
    // statistika nuloveho tahu (vsech kol vcetne nedokonceneho)
    uint64_t         pokusu_nuloveho_tahu = 0;
    uint64_t         odriznuti_nulovym_tahem = 0;
};

// Prohleda pozici a vrati tah, ktery motor zahraje.
// Vstupni pozice se nemeni.
VysledekHledani hledej(const lightred::Pozice& start, const NastaveniHledani& n);

}  // namespace lightred2026
