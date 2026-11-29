// ---------------------------------------------------------------------------
//  LightRed 2026 - vrstva hledani (implementace)
//
//  Negamax s alfa-beta (fail-soft) a PVS. Na hloubce 0 hledani klidu
//  (krok L2), prodlouzeni pri sachu, aspiracni okno v koreni.
//  Krok L3: Zobristovy klice, hash tabulka, opakovani a pravidlo 50 tahu.
//  Krok L4: nulovy tah.
// ---------------------------------------------------------------------------

#include "light_red_2026_search.h"
#include "light_red_2026_eval.h"

#include <algorithm>
#include <chrono>
#include <memory>
#include <random>
#include <utility>

namespace lightred2026 {

using namespace lightred;

// ---------------------------------------------------------------------------
//  Zobristovy klice (ROZBOR-REDMAX.md par. 3.6: uint64_t, mt19937_64,
//  pevne semeno - klice jsou pri kazdem spusteni stejne)
// ---------------------------------------------------------------------------

namespace {

constexpr uint64_t ZOBRIST_SEMENO = 20262026ULL;

struct ZobristCisla {
    uint64_t figura[2][7][9][9]{};   // [strana][figura][x][y]; ZADNA a index 0 = 0
    uint64_t cerny_na_tahu = 0;
    uint64_t rosada[4]{};            // r_Bm, r_Bv, r_Cm, r_Cv
    uint64_t ep_sloupec[9]{};        // 1..8
};

ZobristCisla vytvor_zobrist() {
    ZobristCisla z;
    std::mt19937_64 g(ZOBRIST_SEMENO);
    for (int s = 0; s < 2; ++s)
        for (int f = PESEC; f <= KRAL; ++f)
            for (int x = 1; x <= 8; ++x)
                for (int y = 1; y <= 8; ++y)
                    z.figura[s][f][x][y] = g();
    z.cerny_na_tahu = g();
    for (int i = 0; i < 4; ++i) z.rosada[i] = g();
    for (int x = 1; x <= 8; ++x) z.ep_sloupec[x] = g();
    return z;
}

const ZobristCisla ZOB = vytvor_zobrist();

inline uint64_t z_pole(const Pozice& p, int x, int y) {
    const Policko& c = p.sachovnice[x][y];
    if (c.figura == ZADNA || c.strana > CERNY) return 0;
    return ZOB.figura[c.strana][c.figura][x][y];
}

// Sloupec en passant se pocita jen tehdy, kdyz strana na tahu ma pesce, ktery
// muze brat mimochodem - stejna podminka jako v generatoru jadra (bily pesec
// na (ep.x +- 1, ep.y - 1), cerny na (ep.x +- 1, ep.y + 1)).
inline uint64_t z_en_passant(const Pozice& p) {
    const Bod ep = p.en_passant;
    if (ep.x < 1 || ep.x > 8) return 0;
    const Strana s = p.na_tahu_je;
    const int y = (s == BILY) ? ep.y - 1 : ep.y + 1;
    if (y < 1 || y > 8) return 0;
    for (int dx = -1; dx <= 1; dx += 2) {
        const int x = ep.x + dx;
        if (x < 1 || x > 8) continue;
        const Policko& c = p.sachovnice[x][y];
        if (c.figura == PESEC && c.strana == s) return ZOB.ep_sloupec[ep.x];
    }
    return 0;
}

inline uint64_t z_rosady(const Pozice& p) {
    uint64_t k = 0;
    if (p.r_Bm) k ^= ZOB.rosada[0];
    if (p.r_Bv) k ^= ZOB.rosada[1];
    if (p.r_Cm) k ^= ZOB.rosada[2];
    if (p.r_Cv) k ^= ZOB.rosada[3];
    return k;
}

}  // namespace

uint64_t zobrist_klic(const Pozice& p) {
    uint64_t k = 0;
    for (int x = 1; x <= 8; ++x)
        for (int y = 1; y <= 8; ++y) k ^= z_pole(p, x, y);
    if (p.na_tahu_je == CERNY) k ^= ZOB.cerny_na_tahu;
    k ^= z_rosady(p);
    k ^= z_en_passant(p);
    return k;
}

// Rozdil dotcenych poli rodice a ditete. Pole se vyjmenuji podle stejnych
// podminek, jake pouziva zahraj_tah v jadre; zadne pole se nesmi zapocitat
// dvakrat (XOR by se vyrusil).
uint64_t zobrist_po_tahu(const Pozice& rodic, const Pozice& dite, const Tah& t,
                         uint64_t k) {
    const Bod z  = t.z_pole;
    const Bod na = t.na_pole;
    k ^= z_pole(rodic, z.x, z.y)   ^ z_pole(dite, z.x, z.y);
    k ^= z_pole(rodic, na.x, na.y) ^ z_pole(dite, na.x, na.y);

    const Figura tazena = rodic.sachovnice[z.x][z.y].figura;
    // en passant: sebrany pesec stoji na (na.x, z.y)
    if (tazena == PESEC && na.x == rodic.en_passant.x && na.y == rodic.en_passant.y &&
        z.x != na.x)
        k ^= z_pole(rodic, na.x, z.y) ^ z_pole(dite, na.x, z.y);
    // rosada: jadro pozna rosadu podle krale na cilovem poli a skoku o 2 sloupce
    if (dite.sachovnice[na.x][na.y].figura == KRAL && (z.x - na.x == 2 || na.x - z.x == 2)) {
        const int y = z.y;
        if (na.x == 7) {
            k ^= z_pole(rodic, 8, y) ^ z_pole(dite, 8, y);
            k ^= z_pole(rodic, 6, y) ^ z_pole(dite, 6, y);
        } else {
            k ^= z_pole(rodic, 1, y) ^ z_pole(dite, 1, y);
            k ^= z_pole(rodic, 4, y) ^ z_pole(dite, 4, y);
        }
    }
    k ^= z_rosady(rodic) ^ z_rosady(dite);
    k ^= z_en_passant(rodic) ^ z_en_passant(dite);
    if (rodic.na_tahu_je != dite.na_tahu_je) k ^= ZOB.cerny_na_tahu;
    return k;
}

uint64_t zobrist_po_nulovem_tahu(const Pozice& rodic, const Pozice& dite, uint64_t k) {
    k ^= z_en_passant(rodic) ^ z_en_passant(dite);
    if (rodic.na_tahu_je != dite.na_tahu_je) k ^= ZOB.cerny_na_tahu;
    return k;
}

// ---------------------------------------------------------------------------
//  Hash tabulka
// ---------------------------------------------------------------------------

HashTabulka::HashTabulka(int megabajtu) {
    const std::size_t bajtu = static_cast<std::size_t>(megabajtu < 0 ? 0 : megabajtu)
                              * 1024u * 1024u;
    std::size_t n = 1;
    while (n * 2 * sizeof(ZaznamHash) <= bajtu) n *= 2;
    zaznamy_.assign(n, ZaznamHash{});
    maska_ = n - 1;
}

void HashTabulka::vymaz() {
    std::fill(zaznamy_.begin(), zaznamy_.end(), ZaznamHash{});
}

namespace {

using Hodiny = std::chrono::steady_clock;

// Kontrola casu a priznaku zastav po kazdych 2048 uzlech.
constexpr uint64_t MASKA_KONTROLY = 2047;

// Klice razeni. Vetsi = drive.
constexpr int KLIC_TABULKA = 4000000;   // tah z hash tabulky
constexpr int KLIC_PV      = 3000000;
constexpr int KLIC_BRANI   = 2000000;   // + 16 * hodnota obeti - poradi utocnika
constexpr int KLIC_KILLER1 = 1000002;
constexpr int KLIC_KILLER2 = 1000001;

// Aspiracni okno: prvni polosirka a posledni polosirka pred plnym oknem.
// Pro matove hodnoty (HRANICE_MATU v hlavicce) se aspirace nepouziva.
constexpr int ASPIRACE_DELTA     = 50;
constexpr int ASPIRACE_MAX_DELTA = 400;

// Nulovy tah: redukce R = 2, od teto hloubky R = 3.
constexpr int NULOVY_TAH_R3_OD = 7;

// Pravidlo 50 tahu: 100 pultahu bez braní a tahu pescem.
constexpr int PULTAHU_50 = 100;

inline Strana oponent(Strana s) { return s == BILY ? CERNY : BILY; }

inline bool stejny_tah(const Tah& a, const Tah& b) {
    return a.z_pole.x  == b.z_pole.x  && a.z_pole.y  == b.z_pole.y &&
           a.na_pole.x == b.na_pole.x && a.na_pole.y == b.na_pole.y &&
           a.promen_pesce == b.promen_pesce;
}

// Tah do 16 bitu: 3 bity na kazdou souradnici (1..8 -> 0..7), 3 bity
// promena, nejvyssi bit = platny tah (0 = zadny tah).
inline uint16_t zabal_tah(const Tah& t) {
    return static_cast<uint16_t>(0x8000u |
                                 unsigned(t.z_pole.x - 1) |
                                 unsigned(t.z_pole.y - 1) << 3 |
                                 unsigned(t.na_pole.x - 1) << 6 |
                                 unsigned(t.na_pole.y - 1) << 9 |
                                 (unsigned(t.promen_pesce) & 7u) << 12);
}

inline const Bod& kral(const Pozice& p, Strana s) {
    return s == BILY ? p.pozice_bileho_krale : p.pozice_cerneho_krale;
}

// Je strana na tahu v sachu? Pozor na nazev v jadre:
// otestuj_zda_neni_napadene vraci true, kdyz JE pole napadene.
inline bool v_sachu(const Pozice& p) {
    const Bod& k = kral(p, p.na_tahu_je);
    return otestuj_zda_neni_napadene(p, k.x, k.y, oponent(p.na_tahu_je));
}

// Ma strana na tahu aspon jednu figuru krome krale a pescu? Bez ni se nulovy
// tah nepouziva (v koncovkach kral + pesci hrozi zugzwang).
inline bool ma_figuru(const Pozice& p) {
    const Strana s = p.na_tahu_je;
    for (int x = 1; x <= 8; ++x)
        for (int y = 1; y <= 8; ++y) {
            const Policko& c = p.sachovnice[x][y];
            if (c.strana == s && c.figura != ZADNA && c.figura != PESEC && c.figura != KRAL)
                return true;
        }
    return false;
}

// Zahraje tah do 'dite' (kopie 'rodic'), prepne stranu na tahu (jadro to
// nedela), nastavi pultahy_bez_zmeny (jadro ho taky nemeni: po braní vcetne
// en passant nebo tahu pescem 0, jinak +1) a vrati, zda je tah legalni -
// tj. zda tahnouci strana nenechala vlastniho krale napadeneho.
inline bool zahraj_legalne(const Pozice& rodic, Pozice& dite, const Tah& t) {
    dite = rodic;
    zahraj_tah(dite, t);
    const Strana tahnul = rodic.na_tahu_je;
    dite.na_tahu_je = oponent(tahnul);
    const bool nevratny =
        rodic.sachovnice[t.z_pole.x][t.z_pole.y].figura == PESEC ||
        rodic.sachovnice[t.na_pole.x][t.na_pole.y].figura != ZADNA;
    dite.pultahy_bez_zmeny = nevratny ? 0 : rodic.pultahy_bez_zmeny + 1;
    const Bod& k = kral(dite, tahnul);
    return !otestuj_zda_neni_napadene(dite, k.x, k.y, dite.na_tahu_je);
}

// Braní (vcetne en passant) nebo promena pesce. Vraci hodnotu obeti
// pro MVV/LVA; promena pricita zisk z promeny. -1 = tichy tah.
inline int hodnota_brani(const Pozice& p, const Tah& t) {
    const Policko& z  = p.sachovnice[t.z_pole.x][t.z_pole.y];
    const Policko& na = p.sachovnice[t.na_pole.x][t.na_pole.y];
    int obet = -1;
    if (na.figura != ZADNA) {
        obet = HODNOTA_FIGURY[na.figura];
    } else if (z.figura == PESEC && t.z_pole.x != t.na_pole.x) {
        obet = HODNOTA_FIGURY[PESEC];                  // en passant
    }
    if (z.figura == PESEC && (t.na_pole.y == 1 || t.na_pole.y == 8)) {
        Figura nova = t.promen_pesce;
        if (nova != DAMA && nova != VEZ && nova != STRELEC && nova != JEZDEC)
            nova = DAMA;                               // jako zahraj_tah
        obet = (obet < 0 ? 0 : obet) + HODNOTA_FIGURY[nova] - HODNOTA_FIGURY[PESEC];
    }
    return obet;
}

// Klic MVV/LVA: hodnota obeti sestupne, pri shode levnejsi utocnik drive.
// Poradi utocnika je poradi enumu Figura (pesec .. kral), tedy kral jako
// nejdrazsi - jeho hodnota 0 v tabulce by ho jinak radila jako nejlevnejsiho.
inline int klic_brani(const Pozice& p, const Tah& t, int obet) {
    const Figura utocnik = p.sachovnice[t.z_pole.x][t.z_pole.y].figura;
    return KLIC_BRANI + 16 * obet - static_cast<int>(utocnik);
}

// Vysledek kontroly remizy v uzlu.
enum class Konec { ZADNY, REMIZA, MAT_PRED_50 };

struct Hledani {
    // Pozice na kazdem pultahu. Na halde, ne na zasobniku: Pozice ma kvuli
    // seznamu tahu kolem 10 kB a vlakno JNI ma maly zasobnik.
    Pozice uzel[MAX_PULTAHU + 1];
    // Zobristuv klic pozice na kazdem pultahu (jen hlavni strom).
    uint64_t klic[MAX_PULTAHU + 1];

    // trojuhelnikova tabulka hlavni varianty
    Tah pv[MAX_PULTAHU + 1][MAX_PULTAHU];
    int pv_delka[MAX_PULTAHU + 1];

    // hlavni varianta minuleho kola - pro razeni
    Tah minula_pv[MAX_PULTAHU];
    int minula_pv_delka = 0;

    Tah  killer[MAX_PULTAHU + 1][2];
    bool killer_platny[MAX_PULTAHU + 1][2];

    // Klice, ktere se v historii partie pred korenem vyskytuji aspon dvakrat.
    std::vector<uint64_t> dvakrat_v_historii;

    HashTabulka* tabulka = nullptr;

    // Vedl do uzlu na pultahu 'ply' nulovy tah? (ne dvakrat po sobe)
    bool po_nulovem[MAX_PULTAHU + 1];
    uint64_t pokusu_nuloveho = 0;
    uint64_t odriznuti_nulovym = 0;

    uint64_t uzlu = 0;
    bool     preruseno = false;
    int      hloubka_kola = 0;      // hloubka aktualniho kola (strop prodlouzeni)

    const NastaveniHledani* nast = nullptr;
    Hodiny::time_point start;

    void kontroluj() {
        if (nast->zastav && nast->zastav->load(std::memory_order_relaxed)) {
            preruseno = true;
            return;
        }
        if (nast->cas_ms > 0) {
            const auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(
                                Hodiny::now() - start).count();
            if (ms >= nast->cas_ms) preruseno = true;
        }
    }

    void uloz_killer(int ply, const Tah& t) {
        if (killer_platny[ply][0] && stejny_tah(killer[ply][0], t)) return;
        killer[ply][1] = killer[ply][0];
        killer_platny[ply][1] = killer_platny[ply][0];
        killer[ply][0] = t;
        killer_platny[ply][0] = true;
    }

    // Ma strana na tahu v uzlu 'ply' aspon jeden legalni tah?
    // Pouziva uzel[ply + 1] jako odkladaci misto.
    bool ma_legalni_tah(int ply) {
        Pozice& p = uzel[ply];
        zjisti_vsechny_legalni_tahy(p);
        for (int i = 0; i < p.pocet_moznych_tahu; ++i)
            if (zahraj_legalne(p, uzel[ply + 1], p.tahy[i])) return true;
        return false;
    }

    // Remizy v uzlu hlavniho stromu (ply >= 1):
    //  - pozice uz byla na ceste od korene vcetne korene (zpet jen
    //    o pultahy_bez_zmeny, po dvou pultazich),
    //  - pozice se v partii pred korenem vyskytla aspon dvakrat - kontroluje
    //    se jen, kdyz od korene nepadl nevratny ani nulovy tah
    //    (pultahy_bez_zmeny >= ply); jinak se pozice z partie opakovat
    //    nemuze a za nulovym tahem by se opakovani jen falesne zdalo,
    //  - pultahy_bez_zmeny >= 100, krome matu (mat ma prednost).
    // Nulovy tah nastavi pultahy_bez_zmeny = 0, takze se opakovani ani
    // 50 tahu pres nej nepocitaji.
    Konec konec_partie(int ply) {
        const uint64_t k = klic[ply];
        const int bez_zmeny = uzel[ply].pultahy_bez_zmeny;
        for (int j = ply - 2; j >= 0 && ply - j <= bez_zmeny; j -= 2)
            if (klic[j] == k) return Konec::REMIZA;
        if (bez_zmeny >= ply)
            for (const uint64_t h : dvakrat_v_historii)
                if (h == k) return Konec::REMIZA;
        if (bez_zmeny >= PULTAHU_50) {
            if (v_sachu(uzel[ply]) && !ma_legalni_tah(ply)) return Konec::MAT_PRED_50;
            return Konec::REMIZA;
        }
        return Konec::ZADNY;
    }

    // Hledani klidu: jen braní (vcetne en passant) a promeny, stand pat.
    // Mat ani sach se tu neresi - stand pat plati i v sachu (vedome
    // zjednoduseni, viz denik L2). Hlavni varianta se neprodluzuje.
    // Remizy ani tabulka se tu neresi (braní je nevratne).
    int klid(int ply, int alfa, int beta) {
        pv_delka[ply] = 0;

        if ((++uzlu & MASKA_KONTROLY) == 0) kontroluj();
        if (preruseno) return 0;

        Pozice& p = uzel[ply];
        const int stand_pat = hodnoceni(p);
        if (ply >= MAX_PULTAHU) return stand_pat;      // pojistka hloubky
        if (stand_pat >= beta) return stand_pat;
        if (stand_pat > alfa) alfa = stand_pat;
        int nejlepsi = stand_pat;

        zjisti_vsechny_legalni_tahy(p);

        // vyfiltrovat braní a promeny, klic MVV/LVA jako v negamaxu
        int pocet = 0;
        int klic_r[MAX_TAHU];
        for (int i = 0; i < p.pocet_moznych_tahu; ++i) {
            const int obet = hodnota_brani(p, p.tahy[i]);
            if (obet < 0) continue;
            p.tahy[pocet] = p.tahy[i];
            klic_r[pocet] = klic_brani(p, p.tahy[i], obet);
            ++pocet;
        }

        for (int n = 0; n < pocet; ++n) {
            int vyber = n;
            for (int i = n + 1; i < pocet; ++i)
                if (klic_r[i] > klic_r[vyber]) vyber = i;
            if (vyber != n) {
                std::swap(p.tahy[n], p.tahy[vyber]);
                std::swap(klic_r[n], klic_r[vyber]);
            }
            if (!zahraj_legalne(p, uzel[ply + 1], p.tahy[n])) continue;

            const int hodnota = -klid(ply + 1, -beta, -alfa);
            if (preruseno) return 0;

            if (hodnota > nejlepsi) {
                nejlepsi = hodnota;
                if (hodnota > alfa) alfa = hodnota;
                if (hodnota >= beta) break;
            }
        }
        return nejlepsi;
    }

    int negamax(int ply, int hloubka, int alfa, int beta, bool na_ceste_pv) {
        // --- remizy: v kazdem uzlu hlavniho stromu s ply >= 1, i na hloubce
        //     0 pred klidem, pred tabulkou ---
        if (ply >= 1) {
            const Konec konec = konec_partie(ply);
            if (konec != Konec::ZADNY) {
                pv_delka[ply] = 0;
                if ((++uzlu & MASKA_KONTROLY) == 0) kontroluj();
                if (preruseno) return 0;
                return konec == Konec::REMIZA ? 0 : -MAT + ply;
            }
        }

        if (hloubka == 0) return klid(ply, alfa, beta);

        pv_delka[ply] = 0;

        if ((++uzlu & MASKA_KONTROLY) == 0) kontroluj();
        if (preruseno) return 0;

        Pozice& p = uzel[ply];
        const uint64_t k = klic[ply];
        const int alfa0 = alfa;

        // --- hash tabulka: odriznuti jen v uzlech s nulovym oknem, jinak
        //     jen tah ---
        uint16_t tah_tabulky = 0;
        if (tabulka) {
            const ZaznamHash z = tabulka->slot(k);
            if (z.druh != PRAZDNY && z.klic == k) {
                tah_tabulky = z.tah;
                if (ply >= 1 && beta - alfa == 1 && z.hloubka >= hloubka) {
                    const int h = z_tabulky(z.hodnota, ply);
                    if (z.druh == PRESNA || (z.druh == DOLNI && h >= beta) ||
                        (z.druh == HORNI && h <= alfa))
                        return h;
                }
            }
        }

        // --- nulovy tah: po cteni tabulky, pred generovanim tahu ---
        if (nast->nulovy_tah && ply >= 1 && beta - alfa == 1 && hloubka >= 2 &&
            !po_nulovem[ply] && beta > -HRANICE_MATU && beta < HRANICE_MATU &&
            ma_figuru(p) && !v_sachu(p) && hodnoceni(p) >= beta) {
            Pozice& dite = uzel[ply + 1];
            dite = p;
            dite.na_tahu_je = oponent(p.na_tahu_je);
            dite.en_passant = Bod{0, 0};
            dite.pultahy_bez_zmeny = 0;
            klic[ply + 1] = zobrist_po_nulovem_tahu(p, dite, k);
            po_nulovem[ply + 1] = true;
            const int r = hloubka >= NULOVY_TAH_R3_OD ? 3 : 2;
            const int dalsi = std::max(0, hloubka - 1 - r);
            ++pokusu_nuloveho;
            const int hodnota = -negamax(ply + 1, dalsi, -beta, -beta + 1, false);
            if (preruseno) return 0;
            if (hodnota >= beta) {
                ++odriznuti_nulovym;
                // Mat za nulovym tahem neni dokazany (strana by mohla byt
                // v zugzwangu nebo matovana jen proto, ze netahla), proto
                // se misto nej vraci beta. Do tabulky se nic neuklada.
                return hodnota > HRANICE_MATU ? beta : hodnota;
            }
        }

        zjisti_vsechny_legalni_tahy(p);
        const int pocet = p.pocet_moznych_tahu;

        // --- klice razeni ---
        const bool ma_pv = na_ceste_pv && ply < minula_pv_delka;
        int klic_r[MAX_TAHU];
        bool tichy[MAX_TAHU];
        for (int i = 0; i < pocet; ++i) {
            const Tah& t = p.tahy[i];
            const int obet = hodnota_brani(p, t);
            tichy[i] = obet < 0;
            if (tah_tabulky != 0 && zabal_tah(t) == tah_tabulky) {
                klic_r[i] = KLIC_TABULKA;
            } else if (ma_pv && stejny_tah(t, minula_pv[ply])) {
                klic_r[i] = KLIC_PV;
            } else if (!tichy[i]) {
                klic_r[i] = klic_brani(p, t, obet);
            } else if (killer_platny[ply][0] && stejny_tah(t, killer[ply][0])) {
                klic_r[i] = KLIC_KILLER1;
            } else if (killer_platny[ply][1] && stejny_tah(t, killer[ply][1])) {
                klic_r[i] = KLIC_KILLER2;
            } else {
                klic_r[i] = 0;
            }
        }

        int nejlepsi = -NEKONECNO;
        Tah nejlepsi_tah{};
        int legalnich = 0;

        for (int n = 0; n < pocet; ++n) {
            // vyber nejvyssiho klice; pri shode drive vygenerovany tah
            int vyber = n;
            for (int i = n + 1; i < pocet; ++i)
                if (klic_r[i] > klic_r[vyber]) vyber = i;
            if (vyber != n) {
                std::swap(p.tahy[n], p.tahy[vyber]);
                std::swap(klic_r[n], klic_r[vyber]);
                std::swap(tichy[n], tichy[vyber]);
            }
            const Tah& t = p.tahy[n];

            if (!zahraj_legalne(p, uzel[ply + 1], t)) continue;
            ++legalnich;
            klic[ply + 1] = zobrist_po_tahu(p, uzel[ply + 1], t, k);
            po_nulovem[ply + 1] = false;

            // Prodlouzeni pri sachu: dite v sachu se hleda o pultah hloubeji.
            // Strop: jen dokud ply < 2 x hloubka kola a horizont hlavniho
            // hledani (ply + 1 + hloubka ditete) nepresahne MAX_PULTAHU - 1.
            int dalsi = hloubka - 1;
            if (ply < 2 * hloubka_kola && ply + 1 + hloubka <= MAX_PULTAHU - 1 &&
                v_sachu(uzel[ply + 1]))
                dalsi = hloubka;

            // PVS: prvni legalni tah plnym oknem, ostatni nulovym; kdyz nulove
            // okno vrati hodnotu ostre uvnitr (alfa, beta), prehleda se plnym.
            const bool dite_na_pv = ma_pv && stejny_tah(t, minula_pv[ply]);
            int hodnota;
            if (legalnich == 1) {
                hodnota = -negamax(ply + 1, dalsi, -beta, -alfa, dite_na_pv);
            } else {
                hodnota = -negamax(ply + 1, dalsi, -alfa - 1, -alfa, dite_na_pv);
                if (preruseno) return 0;
                if (hodnota > alfa && hodnota < beta)
                    hodnota = -negamax(ply + 1, dalsi, -beta, -alfa, dite_na_pv);
            }
            if (preruseno) return 0;

            if (hodnota > nejlepsi) {
                nejlepsi = hodnota;
                if (hodnota > alfa) {
                    alfa = hodnota;
                    nejlepsi_tah = t;
                    pv[ply][0] = t;
                    for (int i = 0; i < pv_delka[ply + 1]; ++i)
                        pv[ply][i + 1] = pv[ply + 1][i];
                    pv_delka[ply] = pv_delka[ply + 1] + 1;
                }
                if (hodnota >= beta) {
                    if (tichy[n]) uloz_killer(ply, t);
                    break;
                }
            }
        }

        if (legalnich == 0) {
            nejlepsi = v_sachu(p) ? -MAT + ply : 0;   // mat / pat
            uloz_do_tabulky(k, ply, hloubka, nejlepsi, PRESNA, nullptr);
            return nejlepsi;
        }

        // --- zapis do tabulky po dokonceni uzlu (ne pri preruseni) ---
        if (nejlepsi >= beta)
            uloz_do_tabulky(k, ply, hloubka, nejlepsi, DOLNI, &nejlepsi_tah);
        else if (nejlepsi > alfa0)
            uloz_do_tabulky(k, ply, hloubka, nejlepsi, PRESNA, &nejlepsi_tah);
        else
            uloz_do_tabulky(k, ply, hloubka, nejlepsi, HORNI, nullptr);

        return nejlepsi;
    }

    // Jedna politika nahrazovani (ROZBOR-REDMAX.md par. 3.1): prepisuje se
    // vzdy, krome pripadu, kdy ve slotu lezi stejny klic s vetsi hloubkou.
    // Zaznam se sestavi cely a zapise jednim prirazenim. Bez tahu (horni mez,
    // mat, pat) zustane tah, ktery ve slotu byl pro stejny klic.
    void uloz_do_tabulky(uint64_t k, int ply, int hloubka, int hodnota, DruhMeze druh,
                         const Tah* tah) {
        if (!tabulka) return;
        ZaznamHash& slot = tabulka->slot(k);
        const bool stejny = slot.druh != PRAZDNY && slot.klic == k;
        if (stejny && slot.hloubka > hloubka) return;
        ZaznamHash z;
        z.klic    = k;
        z.tah     = tah ? zabal_tah(*tah) : (stejny ? slot.tah : uint16_t(0));
        z.hodnota = static_cast<int16_t>(do_tabulky(hodnota, ply));
        z.hloubka = static_cast<int8_t>(hloubka);
        z.druh    = druh;
        slot = z;
    }
};

}  // namespace

VysledekHledani hledej(const Pozice& start, const NastaveniHledani& n) {
    VysledekHledani v;
    const auto t0 = Hodiny::now();

    auto h = std::make_unique<Hledani>();
    h->nast  = &n;
    h->start = t0;
    h->tabulka = n.tabulka;
    for (int i = 0; i <= MAX_PULTAHU; ++i) {
        h->killer_platny[i][0] = h->killer_platny[i][1] = false;
        h->pv_delka[i] = 0;
        h->po_nulovem[i] = false;
    }

    // --- historie partie: klice, ktere se v ni vyskytuji aspon dvakrat ---
    if (n.historie && n.delka_historie > 0) {
        std::vector<uint64_t> serazene(n.historie, n.historie + n.delka_historie);
        std::sort(serazene.begin(), serazene.end());
        for (std::size_t i = 1; i < serazene.size(); ++i)
            if (serazene[i] == serazene[i - 1] &&
                (h->dvakrat_v_historii.empty() || h->dvakrat_v_historii.back() != serazene[i]))
                h->dvakrat_v_historii.push_back(serazene[i]);
    }

    // --- legalni tahy v koreni: mat, pat a zalozni tah ---
    Pozice koren = start;
    zjisti_vsechny_legalni_tahy(koren);
    Tah prvni_legalni{};
    bool je_legalni = false;
    for (int i = 0; i < koren.pocet_moznych_tahu && !je_legalni; ++i)
        if (zahraj_legalne(koren, h->uzel[1], koren.tahy[i])) {
            prvni_legalni = koren.tahy[i];
            je_legalni = true;
        }

    if (!je_legalni) {
        // Pozor: MAT tu je lightred2026::MAT (hodnota), stav je lightred::MAT.
        v.stav = v_sachu(start) ? lightred::MAT : lightred::PAT;
        v.hodnota = (v.stav == lightred::MAT) ? -MAT : 0;
        v.sekundy = std::chrono::duration<double>(Hodiny::now() - t0).count();
        return v;
    }

    int max_hloubka = n.max_hloubka;
    if (max_hloubka < 1) max_hloubka = 1;
    if (max_hloubka > MAX_PULTAHU - 1) max_hloubka = MAX_PULTAHU - 1;

    h->klic[0] = zobrist_klic(start);

    // --- iterativni prohlubovani, od hloubky 2 s aspiracnim oknem ---
    for (int d = 1; d <= max_hloubka; ++d) {
        h->hloubka_kola = d;

        // Okno = minula hodnota +- 50. Pri selhani se rozsiri selhana strana
        // (50 -> 100 -> 200 -> 400), po selhani se 400 plne okno. Minula
        // hodnota matova nebo hloubka 1: hned plne okno.
        const int minula = v.hodnota;
        const bool aspirace = d >= 2 && minula > -HRANICE_MATU && minula < HRANICE_MATU;
        int delta_dolu  = ASPIRACE_DELTA;
        int delta_nahoru = ASPIRACE_DELTA;
        int alfa = aspirace ? minula - delta_dolu  : -NEKONECNO;
        int beta = aspirace ? minula + delta_nahoru : NEKONECNO;

        int hodnota;
        for (;;) {
            h->uzel[0] = start;
            hodnota = h->negamax(0, d, alfa, beta, true);
            if (h->preruseno) break;
            if (hodnota <= alfa) {                       // selhani dolu
                if (delta_dolu >= ASPIRACE_MAX_DELTA) {
                    alfa = -NEKONECNO;
                    beta = NEKONECNO;
                } else {
                    delta_dolu *= 2;
                    alfa = minula - delta_dolu;
                }
            } else if (hodnota >= beta) {                // selhani nahoru
                if (delta_nahoru >= ASPIRACE_MAX_DELTA) {
                    alfa = -NEKONECNO;
                    beta = NEKONECNO;
                } else {
                    delta_nahoru *= 2;
                    beta = minula + delta_nahoru;
                }
            } else {
                break;                                   // hodnota uvnitr okna
            }
        }
        if (h->preruseno) break;            // nedokoncene kolo se zahodi

        v.hodnota = hodnota;
        v.dosazena_hloubka = d;
        v.delka_varianty = h->pv_delka[0];
        for (int i = 0; i < v.delka_varianty; ++i) v.varianta[i] = h->pv[0][i];
        v.tah_nalezen = v.delka_varianty > 0;
        if (v.tah_nalezen) v.nejlepsi_tah = v.varianta[0];

        h->minula_pv_delka = v.delka_varianty;
        for (int i = 0; i < v.delka_varianty; ++i) h->minula_pv[i] = v.varianta[i];

        if (n.hlaseni) {
            PrubeznyVysledek pr;
            pr.hloubka        = d;
            pr.hodnota        = v.hodnota;
            pr.uzlu           = h->uzlu;
            pr.nejlepsi_tah   = v.nejlepsi_tah;
            pr.tah_nalezen    = v.tah_nalezen;
            pr.delka_varianty = v.delka_varianty;
            for (int i = 0; i < v.delka_varianty; ++i) pr.varianta[i] = v.varianta[i];
            n.hlaseni(n.hlaseni_kontext, pr);
        }

        // Krok L8: konec prohlubovani po nalezeni matu (jako RedMAX
        // red_max_search.cpp r. 1505 a Crafty crafty_search.cpp r. 1732).
        // Mat za p pultahu (dany i dostavany), ktery lezi uvnitr nominalni
        // hloubky d (p <= d): strom do hloubky d je prohledany cely, kratsi
        // mat by se uz nasel, dalsi kolo nic nezmeni. Mat za horizontem
        // (p > d, nasel ho jen prodlouzeni pri sachu) se dal prohlubuje.
        // Vyhrada (nulovy tah, stropy prodlouzeni) v deniku, oddil L8.
        if (hodnota > HRANICE_MATU || hodnota < -HRANICE_MATU) {
            const int pultahu_do_matu = MAT - (hodnota > 0 ? hodnota : -hodnota);
            if (pultahu_do_matu <= d) break;
        }
    }

    v.preruseno = h->preruseno;
    v.uzlu = h->uzlu;
    v.pokusu_nuloveho_tahu = h->pokusu_nuloveho;
    v.odriznuti_nulovym_tahem = h->odriznuti_nulovym;
    v.stav = NORMALNI;

    if (!v.tah_nalezen) {
        // nedobehla ani hloubka 1
        v.nejlepsi_tah = prvni_legalni;
        v.tah_nalezen = true;
        v.varianta[0] = prvni_legalni;
        v.delka_varianty = 1;
    }

    v.sekundy = std::chrono::duration<double>(Hodiny::now() - t0).count();
    return v;
}

}  // namespace lightred2026
