// ---------------------------------------------------------------------------
//  LightRed 2026 - vrstva UCI (implementace)
//
//  Opis podle red_max_uci.cpp a uci.cpp (Light Red), ne sdileny kod.
// ---------------------------------------------------------------------------

#include "light_red_2026_uci.h"
#include "uci.h"    // lightred::tahy_se_zapisem, lightred::rozdel (stejne jadro)

#include <algorithm>
#include <cctype>
#include <chrono>
#include <cstdlib>
#include <new>
#include <sstream>

namespace lightred2026 {

using lightred::Bod;
using lightred::Pozice;
using lightred::Tah;

namespace {

const char* JMENO = "LightRed 2026";
const char* AUTOR = "Stanislav, 2026";

inline std::string mala_pismena(std::string s) {
    std::transform(s.begin(), s.end(), s.begin(),
                   [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    return s;
}

// Tah do jednoho cisla pro atomicky snimek: 4 bity na souradnici a promenu.
unsigned zabal_tah(const Tah& t) {
    return (static_cast<unsigned>(t.z_pole.x)  << 16) |
           (static_cast<unsigned>(t.z_pole.y)  << 12) |
           (static_cast<unsigned>(t.na_pole.x) <<  8) |
           (static_cast<unsigned>(t.na_pole.y) <<  4) |
            static_cast<unsigned>(t.promen_pesce);
}

Tah rozbal_tah(unsigned k) {
    Tah t;
    t.z_pole.x     = static_cast<int>((k >> 16) & 0xF);
    t.z_pole.y     = static_cast<int>((k >> 12) & 0xF);
    t.na_pole.x    = static_cast<int>((k >>  8) & 0xF);
    t.na_pole.y    = static_cast<int>((k >>  4) & 0xF);
    t.promen_pesce = static_cast<lightred::Figura>(k & 0xF);
    return t;
}

// Legalni tahy podle filtru jadra (stejne poradi jako legalmoves Light Redu).
Pozice s_legalnimi_tahy(const Pozice& p) {
    Pozice q = p;
    lightred::zjisti_vsechny_legalni_tahy(q);
    lightred::vymazej_tahy_kdy_je_v_sachu(q);
    return q;
}

}  // namespace

// --- skore do zapisu UCI ----------------------------------------------------
//
// Hledani vraci mat za n pultahu od korene jako MAT - n (dava strana na
// tahu), resp. -(MAT - n) (dostava). UCI chce pocet TAHU strany na tahu:
// N = (n + 1) / 2, zaporne kdyz mat dostava.
//   29999 (n = 1) -> mate 1     29997 (n = 3) -> mate 2
//  -29998 (n = 2) -> mate -1   -29996 (n = 4) -> mate -2
std::string skore_do_uci(int hodnota) {
    if (hodnota > HRANICE_MATU || hodnota < -HRANICE_MATU) {
        const int n = (MAT - std::abs(hodnota) + 1) / 2;
        return "score mate " + std::to_string(hodnota > 0 ? n : -n);
    }
    return "score cp " + std::to_string(hodnota);
}

// --- rozpocet casu (opis z red_max_uci.cpp) ---------------------------------
//
// Zbyvajici cas deleny predpokladanym poctem tahu plus tri ctvrtiny
// prirustku, nikdy vic nez polovina toho, co zbyva.
int rozpocitej_cas(int zbyva_ms, int prirustek_ms, int tahu_do_kontroly) {
    if (zbyva_ms <= 0) return 0;

    const int tahu = (tahu_do_kontroly > 0) ? tahu_do_kontroly : 30;
    int cas = zbyva_ms / tahu + (prirustek_ms * 3) / 4;

    const int strop = zbyva_ms / 2;
    if (cas > strop) cas = strop;
    if (cas < 10)    cas = 10;
    return cas;
}

// --- PrubeznyStav -----------------------------------------------------------
void PrubeznyStav::vynuluj() {
    hloubka_.store(0, std::memory_order_relaxed);
    skore_.store(0, std::memory_order_relaxed);
    uzlu_.store(0, std::memory_order_relaxed);
    tah_.store(0, std::memory_order_relaxed);
}

void PrubeznyStav::zapis(const PrubeznyVysledek& p) {
    skore_.store(p.hodnota, std::memory_order_relaxed);
    uzlu_.store(static_cast<long long>(p.uzlu), std::memory_order_relaxed);
    tah_.store(p.tah_nalezen ? zabal_tah(p.nejlepsi_tah) : 0u, std::memory_order_relaxed);
    // hloubka se zapisuje POSLEDNI - je to priznak, ze ostatni tri hodnoty
    // uz patri k sobe
    hloubka_.store(p.hloubka, std::memory_order_release);
}

std::string PrubeznyStav::text() const {
    const int h = hloubka_.load(std::memory_order_acquire);
    if (h <= 0) return {};
    std::ostringstream o;
    o << "depth " << h
      << ' ' << skore_do_uci(skore_.load(std::memory_order_relaxed))
      << " nodes " << uzlu_.load(std::memory_order_relaxed);
    const unsigned k = tah_.load(std::memory_order_relaxed);
    if (k) o << " pv " << lightred::tah_na_text(rozbal_tah(k));
    return o.str();
}

void UciEngine::hlaseni_trampolina(void* kontext, const PrubeznyVysledek& p) {
    UciEngine* self = static_cast<UciEngine*>(kontext);
    self->prubeh_.zapis(p);
    std::ostringstream o;
    o << "info depth " << p.hloubka
      << ' ' << skore_do_uci(p.hodnota)
      << " nodes " << p.uzlu;
    if (p.tah_nalezen) o << " pv " << lightred::tah_na_text(p.nejlepsi_tah);
    self->info_radky_.push_back(o.str());
}

// --- tabulka ----------------------------------------------------------------
//
// Konstruktor bezi v nativeNew pres JNI, takze alokace nesmi vyhodit:
// bad_alloc se odchyti a zkusi se polovicni velikost az do 1 MB, pak se
// hleda bez tabulky. Hlasi se pres "info string".
bool UciEngine::alokuj_tabulku(int mb) {
    for (int m = mb; m >= HASH_MIN_MB; m /= 2) {
        try {
            std::unique_ptr<HashTabulka> nova(new HashTabulka(m));
            tabulka_ = std::move(nova);
            tabulka_mb_ = m;
            if (m != mb)
                cekajici_.push_back("info string hash " + std::to_string(mb) +
                                    " MB se nepodarilo alokovat, pouzito " +
                                    std::to_string(m) + " MB");
            cekajici_.push_back("info string hash " + std::to_string(m) + " MB");
            return true;
        } catch (...) {
            // zkusit polovinu
        }
    }
    return false;
}

UciEngine::UciEngine() {
    if (!alokuj_tabulku(HASH_VYCHOZI_MB)) {
        tabulka_.reset();
        tabulka_mb_ = 0;
        cekajici_.push_back("info string hash se nepodarilo alokovat, hleda se bez tabulky");
    }
    nova_hra();
}

void UciEngine::nova_hra() {
    lightred::nacti_uvodni_pozici(pozice_);
    if (tabulka_) tabulka_->vymaz();
    historie_.clear();
    zapamatuj_pozici();
}

// Klic aktualni pozice na konec historie. Vola se po kazde zmene pozice,
// takze posledni prvek je vzdycky ta pozice, ve ktere se bude hledat.
void UciEngine::zapamatuj_pozici() {
    historie_.push_back(zobrist_klic(pozice_));
}

void UciEngine::zastav_hledani() {
    {
        std::lock_guard<std::mutex> z(cekani_zamek_);
        zastav_.store(true, std::memory_order_relaxed);
    }
    cekani_cv_.notify_all();
}

// --- tah podle zapisu e2e4 / a7a8q mezi legalnimi tahy (jako uci.cpp) -------
bool UciEngine::najdi_tah(const std::string& zapis, Tah& ven) const {
    if (zapis.size() < 4) return false;

    const int zx = zapis[0] - 'a' + 1;
    const int zy = zapis[1] - '0';
    const int nx = zapis[2] - 'a' + 1;
    const int ny = zapis[3] - '0';

    lightred::Figura promena = lightred::ZADNA;
    if (zapis.size() >= 5) {
        switch (std::tolower(static_cast<unsigned char>(zapis[4]))) {
            case 'q': promena = lightred::DAMA;    break;
            case 'r': promena = lightred::VEZ;     break;
            case 'b': promena = lightred::STRELEC; break;
            case 'n': promena = lightred::JEZDEC;  break;
            default:  return false;
        }
    }

    const Pozice q = s_legalnimi_tahy(pozice_);
    for (int i = 0; i < q.pocet_moznych_tahu; ++i) {
        const Tah& t = q.tahy[i];
        if (t.z_pole.x != zx || t.z_pole.y != zy) continue;
        if (t.na_pole.x != nx || t.na_pole.y != ny) continue;
        if (promena != lightred::ZADNA && t.promen_pesce != promena) continue;
        ven = t;
        return true;
    }
    return false;
}

// Zahraje tah, prepne stranu, pocitadla jako zahraj_a_prepni v uci.cpp
// a prida klic nove pozice do historie. Tudy jdou obe cesty: applymove
// i tahy z position ... moves.
void UciEngine::zahraj_a_prepni(const Tah& t) {
    const bool byl_pesec =
        pozice_.sachovnice[t.z_pole.x][t.z_pole.y].figura == lightred::PESEC;
    const bool bere =
        pozice_.sachovnice[t.na_pole.x][t.na_pole.y].figura != lightred::ZADNA ||
        (byl_pesec && t.na_pole.x == pozice_.en_passant.x &&
                      t.na_pole.y == pozice_.en_passant.y);
    const lightred::Strana tahl = pozice_.na_tahu_je;

    lightred::zahraj_tah(pozice_, t);
    pozice_.na_tahu_je = (tahl == lightred::BILY) ? lightred::CERNY : lightred::BILY;

    if (byl_pesec || bere) pozice_.pultahy_bez_zmeny = 0;
    else                   ++pozice_.pultahy_bez_zmeny;
    if (tahl == lightred::CERNY) ++pozice_.cislo_tahu;

    zapamatuj_pozici();
}

// --- position startpos|fen ... [moves ...] ----------------------------------
bool UciEngine::nastav_pozici(const std::vector<std::string>& slova, size_t od) {
    size_t i = od;
    if (i >= slova.size()) return false;

    // Nova pozice je zacatek nove partie: historie se zalozi znovu.
    historie_.clear();

    if (slova[i] == "startpos") {
        lightred::nacti_uvodni_pozici(pozice_);
        ++i;
    } else if (slova[i] == "fen") {
        ++i;
        std::string fen;
        while (i < slova.size() && slova[i] != "moves") {
            if (!fen.empty()) fen += ' ';
            fen += slova[i];
            ++i;
        }
        if (!lightred::nacti_fen(pozice_, fen)) {
            lightred::nacti_uvodni_pozici(pozice_);
            zapamatuj_pozici();
            return false;
        }
    } else {
        zapamatuj_pozici();
        return false;
    }

    zapamatuj_pozici();

    if (i < slova.size() && slova[i] == "moves") {
        ++i;
        for (; i < slova.size(); ++i) {
            Tah t;
            if (!najdi_tah(slova[i], t)) return false;
            zahraj_a_prepni(t);
        }
    }
    return true;
}

// --- setoption name <jmeno> value <hodnota> ---------------------------------
std::vector<std::string> UciEngine::nastav_volbu(const std::vector<std::string>& slova) {
    std::string jmeno, hodnota;
    size_t i = 1;
    if (i < slova.size() && slova[i] == "name") {
        ++i;
        while (i < slova.size() && slova[i] != "value") {
            if (!jmeno.empty()) jmeno += ' ';
            jmeno += slova[i];
            ++i;
        }
    }
    if (i < slova.size() && slova[i] == "value") {
        ++i;
        while (i < slova.size()) {
            if (!hodnota.empty()) hodnota += ' ';
            hodnota += slova[i];
            ++i;
        }
    }

    const std::string j = mala_pismena(jmeno);
    if (j == "hash") {
        int mb = std::atoi(hodnota.c_str());
        mb = std::max(HASH_MIN_MB, std::min(HASH_MAX_MB, mb));
        // Pri neuspechu zustane stara tabulka (alokuj_tabulku ji prepise jen
        // pri uspechu). Prealokace je tu mezi dvema go bezpecna.
        if (!alokuj_tabulku(mb))
            cekajici_.push_back("info string hash " + std::to_string(mb) +
                                " MB se nepodarilo alokovat, zustava " +
                                std::to_string(tabulka_mb_) + " MB");
    } else if (j == "depth") {
        max_hloubka_ = std::max(1, std::min(HLOUBKA_MAX, std::atoi(hodnota.c_str())));
    } else {
        return {"info string neznama volba: " + jmeno};
    }
    return {};
}

// --- go ---------------------------------------------------------------------
std::vector<std::string> UciEngine::proved_go(const std::vector<std::string>& slova) {
    NastaveniHledani n;
    n.max_hloubka = max_hloubka_;
    n.cas_ms = 0;

    int wtime = 0, btime = 0, winc = 0, binc = 0, movestogo = 0;
    int movetime = 0;
    bool nekonecno = false;
    bool zadana_hloubka = false;

    for (size_t i = 1; i < slova.size(); ++i) {
        const std::string& s = slova[i];
        auto cislo = [&](int implicit) {
            return (i + 1 < slova.size()) ? std::atoi(slova[++i].c_str()) : implicit;
        };
        if      (s == "depth")     { n.max_hloubka = std::max(1, std::min(HLOUBKA_MAX,
                                                                cislo(n.max_hloubka)));
                                     zadana_hloubka = true; }
        else if (s == "movetime")  movetime = cislo(0);
        else if (s == "wtime")     wtime = cislo(0);
        else if (s == "btime")     btime = cislo(0);
        else if (s == "winc")      winc = cislo(0);
        else if (s == "binc")      binc = cislo(0);
        else if (s == "movestogo") movestogo = cislo(0);
        else if (s == "infinite")  nekonecno = true;
    }

    if (movetime > 0) {
        n.cas_ms = movetime;
    } else if (!nekonecno) {
        const bool bily = pozice_.na_tahu_je == lightred::BILY;
        const int zbyva = bily ? wtime : btime;
        const int prir  = bily ? winc  : binc;
        if (zbyva > 0) n.cas_ms = rozpocitej_cas(zbyva, prir, movestogo);
    }

    // Kdyz rozhoduje cas (nebo infinite) a hloubku nikdo nezadal, hloubka
    // nebrzdi: strop 63 a hledani zastavi cas nebo stop.
    if ((n.cas_ms > 0 || nekonecno) && !zadana_hloubka) n.max_hloubka = HLOUBKA_MAX;

    zastav_.store(false, std::memory_order_relaxed);
    prubeh_.vynuluj();
    info_radky_.clear();
    n.zastav = &zastav_;
    n.hlaseni = &UciEngine::hlaseni_trampolina;
    n.hlaseni_kontext = this;
    n.tabulka = tabulka_.get();
    // historie = vsechny klice partie krome posledniho (aktualni pozice)
    if (historie_.size() > 1) {
        n.historie = historie_.data();
        n.delka_historie = static_cast<int>(historie_.size() - 1);
    }

    const auto t0 = std::chrono::steady_clock::now();
    const VysledekHledani v = hledej(pozice_, n);

    // Krok L8: "go infinite" nesmi skoncit bez stop ("Do not exit the search
    // without being told so in this mode!"). Kdyz hledani skonci samo (mat
    // v prohledane hloubce, hloubka 63), bestmove az po stop - jako
    // Stockfish search.cpp r. 218-224, ale bez prazdne smycky: vlakno spi na
    // podminkove promenne a procesor nezatezuje. nativeStop/nativeSearchInfo
    // zamek mostu neberou, takze je cekani neblokuje.
    if (nekonecno) {
        std::unique_lock<std::mutex> z(cekani_zamek_);
        cekani_cv_.wait(z, [this] { return zastav_.load(std::memory_order_relaxed); });
    }

    const long long ms = std::chrono::duration_cast<std::chrono::milliseconds>(
                             std::chrono::steady_clock::now() - t0).count();

    std::vector<std::string> ven = info_radky_;

    std::ostringstream info;
    info << "info depth " << (v.dosazena_hloubka > 0 ? v.dosazena_hloubka : 1)
         << ' ' << skore_do_uci(v.hodnota)
         << " nodes " << v.uzlu
         << " time " << ms;
    if (v.tah_nalezen && v.delka_varianty > 0) {
        info << " pv";
        for (int i = 0; i < v.delka_varianty; ++i)
            info << ' ' << lightred::tah_na_text(v.varianta[i]);
    }
    ven.push_back(info.str());

    if (v.preruseno) ven.push_back("info string hledani preruseno");

    if (v.stav != lightred::NORMALNI || !v.tah_nalezen) {
        ven.push_back(std::string("info string ") +
                      (v.stav == lightred::MAT ? "mat" : (v.stav == lightred::PAT ? "pat"
                                                                                  : "zadny tah")));
        ven.push_back("bestmove (none)");
    } else {
        ven.push_back("bestmove " + lightred::tah_na_text(v.nejlepsi_tah));
    }
    return ven;
}

// --- rozcestnik --------------------------------------------------------------
std::vector<std::string> UciEngine::prikaz(const std::string& radek) {
    const std::vector<std::string> slova = lightred::rozdel(radek);
    if (slova.empty()) return {};

    const std::string& c = slova[0];

    // Cekajici hlaseni (alokace tabulky) jen k odpovedim, ktere UI necte
    // po prvnim radku: uci, isready, setoption, go. U d, legalmoves
    // a sanmoves by rozbila cteni prvniho radku.
    auto s_cekajicimi = [this](std::vector<std::string> odpoved) {
        if (cekajici_.empty()) return odpoved;
        std::vector<std::string> ven = cekajici_;
        cekajici_.clear();
        ven.insert(ven.end(), odpoved.begin(), odpoved.end());
        return ven;
    };

    if (c == "uci") {
        return s_cekajicimi({
            std::string("id name ") + JMENO,
            std::string("id author ") + AUTOR,
            "option name Hash type spin default 16 min 1 max 256",
            "option name Depth type spin default 6 min 1 max 63",
            "uciok"
        });
    }

    if (c == "isready")    return s_cekajicimi({"readyok"});
    if (c == "ucinewgame") { nova_hra(); return {}; }
    if (c == "quit")       { skoncit_ = true; return {}; }
    if (c == "stop")       { zastav_hledani(); return {}; }
    if (c == "setoption")  {
        std::vector<std::string> o = nastav_volbu(slova);
        return s_cekajicimi(o);
    }
    if (c == "go")         return s_cekajicimi(proved_go(slova));

    if (c == "position") {
        if (!nastav_pozici(slova, 1)) return {"info string neplatne position"};
        return {};
    }

    // --- prikazy nad ramec UCI, pro UI ---

    if (c == "legalmoves") {
        const Pozice q = s_legalnimi_tahy(pozice_);
        std::string s;
        for (int i = 0; i < q.pocet_moznych_tahu; ++i) {
            if (!s.empty()) s += ' ';
            s += lightred::tah_na_text(q.tahy[i]);
        }
        return {s};
    }

    // Dvojtecka je oddelovac proto, ze se nevyskytuje ani v zapisu UCI,
    // ani v SAN.
    if (c == "sanmoves") {
        std::string s;
        for (const auto& t : lightred::tahy_se_zapisem(pozice_)) {
            if (!s.empty()) s += ' ';
            s += t.first;
            s += ':';
            s += t.second;
        }
        return {s};
    }

    if (c == "applymove") {
        if (slova.size() < 2) return {"info string chybi tah"};
        Tah t;
        if (!najdi_tah(slova[1], t)) return {"info string nelegalni tah: " + slova[1]};
        zahraj_a_prepni(t);
        return {"ok"};
    }

    if (c == "d" || c == "board") {
        // PRVNI radek je FEN a nic jineho - UI z nej bere prvni radek.
        // Poradi: zadny legalni tah -> mat / pat, jinak >= 100 pultahu ->
        // remiza50, jinak normalni (jako Light Red).
        const Pozice q = s_legalnimi_tahy(pozice_);
        const char* st = (q.stav == lightred::MAT) ? "mat"
                       : (q.stav == lightred::PAT) ? "pat"
                       : (pozice_.pultahy_bez_zmeny >= 100) ? "remiza50"
                       : "normalni";
        return {lightred::zapis_fen(pozice_), std::string("stav ") + st};
    }

    return {"info string neznamy prikaz: " + c};
}

}  // namespace lightred2026
