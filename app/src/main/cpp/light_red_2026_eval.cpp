// ---------------------------------------------------------------------------
//  LightRed 2026 - hodnoceni pozice (implementace)
//
//  Staticky pres celou desku, zadny prirustkovy stav: hodnota pozice
//  nezavisi na ceste, kterou se do ni doslo (hash tabulka, L3).
//  Krok L5: 12 kriterii, kazde pro bileho i cerneho zrcadlove (cerny:
//  rada y -> 9 - y), zvlast stredni hra (SH) a koncovka (K).
// ---------------------------------------------------------------------------

#include "light_red_2026_eval.h"

#include <cstdlib>

namespace lightred2026 {

using namespace lightred;

namespace {

// Vahy (kriterium cislo v komentari, denik L5).
constexpr int NEVYVINUTA_SH          = -10;   // 1
constexpr int JEZDEC_NA_KRUH         = 6;     // 2   x (3 - kruh)
constexpr int STRELEC_POHYBLIVOST    = 3;     // 3   x (n - 7)
constexpr int STRELEC_STRED          = 7;     // 3
constexpr int DVA_STRELCI_SH         = 40;    // 4
constexpr int DVA_STRELCI_K          = 50;    // 4
constexpr int VEZ_OTEVRENY           = 20;    // 5   sloupec bez pescu
constexpr int VEZ_POLOOTEVRENY       = 10;    // 5   bez vlastniho, se souperovym
constexpr int VEZ_SEDMA_RADA         = 15;    // 6
constexpr int ZDVOJENY_SH            = -15;   // 7   x (n - 1)
constexpr int ZDVOJENY_K             = -20;   // 7
constexpr int IZOLOVANY              = -15;   // 8
constexpr int VOLNY_SH[9]            = {0, 0, 5, 5, 10, 15, 25, 40, 0};   // 9 podle rady 2..7
constexpr int VOLNY_K[9]             = {0, 0, 10, 15, 25, 40, 60, 90, 0};
constexpr int KRAL_V_UKRYTU_SH       = 20;    // 10
constexpr int STIT_2_RADA            = 10;    // 11
constexpr int STIT_3_RADA            = 5;     // 11
constexpr int STIT_MAX               = 30;    // 11
constexpr int KRAL_NA_KRUH_K         = 10;    // 12  x (3 - kruh)

// Kruh pole: 0 = d4-e5, 1 = c3-f6, 2 = b2-g7, 3 = okraj.
inline int kruh(int x, int y) {
    const int a = std::abs(2 * x - 9);
    const int b = std::abs(2 * y - 9);
    return (a > b ? a : b) / 2;
}

// Rada z pohledu strany: bily y, cerny 9 - y.
inline int rada(int strana, int y) { return strana == BILY ? y : 9 - y; }
// Absolutni y relativni rady r pro stranu.
inline int y_rady(int strana, int r) { return strana == BILY ? r : 9 - r; }

}  // namespace

int hodnoceni(const Pozice& p, RozpisHodnoceni* rozpis) {
    RozpisHodnoceni r;

    // --- pesci po sloupcich: pocet, nejnizsi a nejvyssi y ---
    int pesci[2][10] = {};
    int min_y[2][10];
    int max_y[2][10];
    for (int s = 0; s < 2; ++s)
        for (int x = 0; x < 10; ++x) { min_y[s][x] = 9; max_y[s][x] = 0; }
    int strelcu[2] = {0, 0};
    int faze = 0;

    for (int x = 1; x <= 8; ++x)
        for (int y = 1; y <= 8; ++y) {
            const Policko& c = p.sachovnice[x][y];
            if (c.figura == ZADNA || c.strana > CERNY) continue;
            const int s = c.strana;
            r.material[s] += HODNOTA_FIGURY[c.figura];
            if (c.figura == PESEC) {
                ++pesci[s][x];
                if (y < min_y[s][x]) min_y[s][x] = y;
                if (y > max_y[s][x]) max_y[s][x] = y;
            } else if (c.figura != KRAL) {
                faze += HODNOTA_FIGURY[c.figura];
                if (c.figura == STRELEC) ++strelcu[s];
            }
        }
    if (faze > FAZE_MAX) faze = FAZE_MAX;

    // --- figury ---
    for (int x = 1; x <= 8; ++x)
        for (int y = 1; y <= 8; ++y) {
            const Policko& c = p.sachovnice[x][y];
            if (c.figura == ZADNA || c.strana > CERNY) continue;
            const int s = c.strana;
            const int o = 1 - s;
            const int rr = rada(s, y);

            switch (c.figura) {
            case JEZDEC: {
                if (rr == 1 && (x == 2 || x == 7)) r.sh[s][1] += NEVYVINUTA_SH;     // 1
                const int b = JEZDEC_NA_KRUH * (3 - kruh(x, y));                    // 2
                r.sh[s][2] += b;
                r.k[s][2] += b;
                break;
            }
            case STRELEC: {
                if (rr == 1 && (x == 3 || x == 6)) r.sh[s][1] += NEVYVINUTA_SH;     // 1
                int n = 0;                                                          // 3
                for (int dx = -1; dx <= 1; dx += 2)
                    for (int dy = -1; dy <= 1; dy += 2)
                        for (int nx = x + dx, ny = y + dy;
                             nx >= 1 && nx <= 8 && ny >= 1 && ny <= 8; nx += dx, ny += dy) {
                            const Policko& d = p.sachovnice[nx][ny];
                            if (d.figura == ZADNA) { ++n; continue; }
                            if (d.strana == o) ++n;
                            break;
                        }
                const int b = STRELEC_POHYBLIVOST * (n - STRELEC_STRED);
                r.sh[s][3] += b;
                r.k[s][3] += b;
                break;
            }
            case VEZ: {
                if (pesci[s][x] == 0) {                                             // 5
                    const int b = pesci[o][x] == 0 ? VEZ_OTEVRENY : VEZ_POLOOTEVRENY;
                    r.sh[s][5] += b;
                    r.k[s][5] += b;
                }
                if (rr == 7) {                                                      // 6
                    r.sh[s][6] += VEZ_SEDMA_RADA;
                    r.k[s][6] += VEZ_SEDMA_RADA;
                }
                break;
            }
            case PESEC: {
                const bool soused = (x > 1 && pesci[s][x - 1] > 0) ||               // 8
                                    (x < 8 && pesci[s][x + 1] > 0);
                if (!soused) {
                    r.sh[s][8] += IZOLOVANY;
                    r.k[s][8] += IZOLOVANY;
                }
                bool volny = true;                                                  // 9
                for (int f = x - 1; f <= x + 1 && volny; ++f) {
                    if (f < 1 || f > 8 || pesci[o][f] == 0) continue;
                    // souperuv pesec pred nim: pro bileho vetsi y, pro cerneho mensi
                    if (s == BILY ? max_y[o][f] > y : min_y[o][f] < y) volny = false;
                }
                if (volny && rr >= 2 && rr <= 7) {
                    r.sh[s][9] += VOLNY_SH[rr];
                    r.k[s][9] += VOLNY_K[rr];
                }
                break;
            }
            case KRAL: {
                if (rr == 1 && (x <= 3 || x >= 7)) {                                // 10
                    r.sh[s][10] += KRAL_V_UKRYTU_SH;
                    int stit = 0;                                                   // 11
                    const int y2 = y_rady(s, 2);
                    const int y3 = y_rady(s, 3);
                    for (int f = x - 1; f <= x + 1; ++f) {
                        if (f < 1 || f > 8) continue;
                        const Policko& a = p.sachovnice[f][y2];
                        const Policko& b = p.sachovnice[f][y3];
                        if (a.figura == PESEC && a.strana == s)      stit += STIT_2_RADA;
                        else if (b.figura == PESEC && b.strana == s) stit += STIT_3_RADA;
                    }
                    r.sh[s][11] += stit > STIT_MAX ? STIT_MAX : stit;
                }
                r.k[s][12] += KRAL_NA_KRUH_K * (3 - kruh(x, y));                    // 12
                break;
            }
            default:
                break;
            }
        }

    for (int s = 0; s < 2; ++s) {
        if (strelcu[s] >= 2) {                                                      // 4
            r.sh[s][4] += DVA_STRELCI_SH;
            r.k[s][4] += DVA_STRELCI_K;
        }
        for (int x = 1; x <= 8; ++x)                                                // 7
            if (pesci[s][x] >= 2) {
                r.sh[s][7] += (pesci[s][x] - 1) * ZDVOJENY_SH;
                r.k[s][7] += (pesci[s][x] - 1) * ZDVOJENY_K;
            }
        for (int i = 1; i <= POCET_KRITERII; ++i) {
            r.sh_celkem[s] += r.sh[s][i];
            r.k_celkem[s] += r.k[s][i];
        }
    }

    // Material + (SH x f + K x (7000 - f)) / 7000, celociselne deleni C++.
    const int sh = r.sh_celkem[BILY] - r.sh_celkem[CERNY];
    const int k  = r.k_celkem[BILY] - r.k_celkem[CERNY];
    r.faze = faze;
    r.bily_minus_cerny = (r.material[BILY] - r.material[CERNY]) +
                         (sh * faze + k * (FAZE_MAX - faze)) / FAZE_MAX;

    if (rozpis) *rozpis = r;
    return p.na_tahu_je == BILY ? r.bily_minus_cerny : -r.bily_minus_cerny;
}

}  // namespace lightred2026
