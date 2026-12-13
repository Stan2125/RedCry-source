package cz.redcry.chess.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cz.redcry.chess.model.PieceType
import cz.redcry.chess.model.Side
import cz.redcry.chess.texty.LocalTexty
import cz.redcry.chess.texty.Texty
import cz.redcry.chess.texty.TextyCz

// Hodiny na obrazovce (krok U24/B): pilulky hodin ve stavovem radku, okno
// Hodiny s nastavenim a ciste funkce pro format casu a vzhled pilulky.
// Logika hodin je v Hodiny.kt a GameViewModel (krok U24/A).

// --- ciste funkce (JVM testy) ------------------------------------------------

/**
 * Cas na hodinach: m:ss (120:00 az 0:10), pod 10 s s desetinami podle
 * desetinneho oddelovace jazyka (0:09,4 / 0:09.4), na nule 0:00.
 * Zaokrouhluje se dolu, jak hodiny ubihaji.
 */
fun formatujCasHodin(ms: Long, texty: Texty = TextyCz): String {
    if (ms <= 0L) return "0:00"
    if (ms >= 10_000L) {
        val s = ms / 1000
        return "" + s / 60 + ":" + (s % 60).toString().padStart(2, '0')
    }
    val desetiny = ms / 100
    return "0:0" + desetiny / 10 + texty.desetinnyOddelovac + desetiny % 10
}

/** Co hodiny prave delaji - pro TalkBack. */
enum class BehHodin { BEZI, STOJI, VYPRSEL }

/**
 * Vzhled jedne pilulky hodin.
 *
 * @param plna       plna FIALOVA s bilym textem (strana na tahu, bez pauzy)
 * @param ikonaPauzy obrysova s ikonou pauzy pred casem (strana na tahu za pauzy)
 * @param cerveny    cerveny text: pod 10 s a na 0:00
 */
data class VzhledHodin(
    val plna: Boolean,
    val ikonaPauzy: Boolean,
    val cerveny: Boolean,
    val beh: BehHodin,
)

/**
 * Vzhled pilulky strany [strana] (krok U24/B). Zvyraznena je strana na
 * tahu na posledni pozici ([HodinyUi.aktivni]); pri listovani zadna, obe
 * obrysove. Za pauzy je strana na tahu obrysova s ikonou pauzy.
 */
fun vzhledHodin(strana: Side, ui: HodinyUi, ms: Long): VzhledHodin {
    val naTahu = ui.aktivni == strana
    return VzhledHodin(
        plna = naTahu && !ui.pauza,
        ikonaPauzy = naTahu && ui.pauza,
        cerveny = ms < 10_000L,
        beh = when {
            ms <= 0L -> BehHodin.VYPRSEL
            ui.bezi == strana -> BehHodin.BEZI
            else -> BehHodin.STOJI
        },
    )
}

/** Popis pilulky pro TalkBack: "Hodiny bílého, 4 minuty 32 sekund, běží". */
fun popisHodin(strana: Side, ms: Long, beh: BehHodin, texty: Texty = TextyCz): String {
    val sekundy = (maxOf(0L, ms) / 1000).toInt()
    return texty.popisHodin(strana, sekundy / 60, sekundy % 60, beh)
}

// --- stavovy radek -------------------------------------------------------------

/**
 * Pismo casu na pilulce hodin. Overeno pri velikosti pisma 1,3 v CZ i EN
 * (Hodnota uprostred, 10:05 a 9:31): radek se vejde, zmensovat netreba.
 */
internal val PISMO_HODIN: TextUnit = 14.sp

/**
 * Text na plne pilulce, kdyz zbyva pod 10 s a na 0:00 (krok U24/C). Plna
 * pilulka ma primary motivu (#6750A4, jako Premyslet); cervena z motivu
 * (error) by na ni nesla cist. #FFB4AB ma proti #6750A4 kontrast asi
 * 3,8 : 1 (text casu je velky). Na obrysove pilulce zustava error.
 */
private val CERVENA_NA_FIALOVE = Color(0xFFFFB4AB)

/**
 * Vzorove texty pro pevnou sirku casu na pilulce (krok U24/C): nejdelsi
 * minuty ("120:00") a desetiny s oddelovacem jazyka ("0:00,0" / "0:00.0").
 * Sirka casu je ta vetsi z nich ([nejsirsi]), takze se pilulka pri
 * ubihani casu ani pri prechodu 0:10 -> 0:09,9 nerozsiri.
 */
fun vzoryCasuHodin(texty: Texty = TextyCz): List<String> =
    listOf("120:00", "0:00" + texty.desetinnyOddelovac + "0")

/** Nejvetsi ze zmerenych sirek (px); prazdny seznam = 0. */
fun nejsirsi(sirky: List<Int>): Int = sirky.maxOrNull() ?: 0

/**
 * Jedny hodiny ve stavovem radku: kral (kresleny jako v pruhu Premyslet)
 * a cas. Klepnuti = pauza ([GameViewModel.onPauzaHodin]). [pismo] se
 * zmensuje, kdyz se radek pri velkem pismu nevejde.
 */
@Composable
internal fun PilulkaHodin(
    strana: Side,
    ms: Long,
    ui: HodinyUi,
    pismo: TextUnit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texty = LocalTexty.current
    val v = vzhledHodin(strana, ui, ms)
    val schema = MaterialTheme.colorScheme
    val tvar = RoundedCornerShape(50)
    val barvaTextu = when {
        v.plna && v.cerveny -> CERVENA_NA_FIALOVE
        v.plna -> schema.onPrimary
        v.cerveny -> schema.error
        else -> schema.onSurface
    }
    // Krok U24/C: plna jako Premyslet (primary), obrys jako pruh Premyslet
    // (1 dp outline). FIALOVA zustava jen Hraj nejlepsi.
    val zaklad = if (v.plna) {
        modifier.background(schema.primary, tvar)
    } else {
        modifier.border(1.dp, schema.outline, tvar)
    }
    val popis = popisHodin(strana, ms, v.beh, texty)
    Row(
        modifier = zaklad
            .clip(tvar)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = popis
            }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Canvas(Modifier.size(16.dp).clearAndSetSemantics { }) {
            drawPiece(PieceType.KING, strana, x = 0f, y = 0f, cell = size.minDimension)
        }
        if (v.ikonaPauzy) {
            // Ikona pauzy: dve svisle cary (zakladni sada ikon Pause nema).
            Canvas(Modifier.size(10.dp).clearAndSetSemantics { }) {
                val sirka = size.width * 0.32f
                drawRect(barvaTextu, Offset(0f, 0f), Size(sirka, size.height))
                drawRect(barvaTextu, Offset(size.width - sirka, 0f), Size(sirka, size.height))
            }
        }
        // Krok U24/C: cas v boxu pevne sirky (nejsirsi vzor v tomto jazyce
        // a velikosti pisma), vystredeny - vpravo zarovnany kratky cas
        // nechaval za kralem diru.
        val styl = TextStyle(
            fontSize = pismo,
            lineHeight = 1.15.em,
            fontWeight = FontWeight.Medium,
            fontFeatureSettings = "tnum",
        )
        val meric = rememberTextMeasurer()
        val hustota = LocalDensity.current
        val sirkaCasu = remember(texty, styl, hustota) {
            val px = nejsirsi(vzoryCasuHodin(texty).map { meric.measure(it, styl).size.width })
            with(hustota) { px.toDp() }
        }
        Box(Modifier.width(sirkaCasu), contentAlignment = Alignment.Center) {
            Text(
                text = formatujCasHodin(ms, texty),
                style = styl,
                color = barvaTextu,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
    }
}

// --- okno Hodiny ----------------------------------------------------------------

/**
 * Okno Hodiny (krok U24/B). Vzhled jako okno Soupeř a (i): Dialog se
 * Surface, zaobleni 16 dp, sirka 92 %, nadpis, obsah, tlacitka dole.
 * Hodnoty se meni jen v okne; Zrušit nic nemeni, Použít preda nove
 * nastaveni ([GameViewModel.onNastaveniHodin] rozhodne, kdy plati).
 * Steppery krokuji [krokMinut] a [krokPridavku], klepnuti na cislo otevre
 * zadani cislem ([ZadaniMezeDialog]); cislo mimo rozsah se srovna na mez,
 * necislo se zahodi. Pri vypnutem vypinaci jsou radky casu neaktivni.
 */
@Composable
internal fun HodinyOkno(
    nastaveni: NastaveniHodin,
    onPouzit: (NastaveniHodin) -> Unit,
    onZrusit: () -> Unit,
) {
    val texty = LocalTexty.current
    var zapnuto by remember { mutableStateOf(nastaveni.zapnuto) }
    var minuty by remember { mutableStateOf(nastaveni.minuty) }
    var pridavek by remember { mutableStateOf(nastaveni.pridavekS) }
    var zadavani by remember { mutableStateOf<Boolean?>(null) } // true minuty, false pridavek

    Dialog(
        onDismissRequest = onZrusit,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(0.92f),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(texty.hodiny, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Switch) { zapnuto = !zapnuto },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(texty.hratSHodinami, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Switch(checked = zapnuto, onCheckedChange = { zapnuto = it })
                    }
                    Spacer(Modifier.height(8.dp))
                    RadekCasu(
                        popisek = texty.casNaPartii,
                        hodnota = texty.minut(minuty),
                        aktivni = zapnuto,
                        onZmena = { minuty = krokMinut(minuty, it) },
                        onKlepnuti = { zadavani = true },
                    )
                    RadekCasu(
                        popisek = texty.pridavekZaTah,
                        hodnota = texty.sekund(pridavek),
                        aktivni = zapnuto,
                        onZmena = { pridavek = krokPridavku(pridavek, it) },
                        onKlepnuti = { zadavani = false },
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        texty.poznamkaPridavku,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.align(Alignment.End)) {
                    TextButton(onClick = onZrusit) { Text(texty.zrusit, fontSize = 13.sp) }
                    TextButton(onClick = {
                        onPouzit(NastaveniHodin(zapnuto, minuty, pridavek).vRozsahu())
                    }) { Text(texty.pouzit, fontSize = 13.sp) }
                }
            }
        }
    }

    zadavani?.let { jeMinuty ->
        val zavri = { zadavani = null }
        if (jeMinuty) {
            ZadaniMezeDialog(
                nadpis = texty.casNaPartii,
                rozsah = "" + NastaveniHodin.MIN_MINUT + "–" + NastaveniHodin.MAX_MINUT,
                hodnota = minuty,
                onPotvrdit = { text ->
                    (ctiZadani(text, NastaveniHodin.MIN_MINUT, NastaveniHodin.MAX_MINUT) as? Zadani.Hodnota)
                        ?.let { minuty = it.hodnota }
                    zavri()
                },
                onDismiss = zavri,
            )
        } else {
            ZadaniMezeDialog(
                nadpis = texty.pridavekZaTah,
                rozsah = "" + NastaveniHodin.MIN_PRIDAVKU + "–" + NastaveniHodin.MAX_PRIDAVKU,
                hodnota = pridavek,
                onPotvrdit = { text ->
                    (ctiZadani(text, NastaveniHodin.MIN_PRIDAVKU, NastaveniHodin.MAX_PRIDAVKU) as? Zadani.Hodnota)
                        ?.let { pridavek = it.hodnota }
                    zavri()
                },
                onDismiss = zavri,
            )
        }
    }
}

/** Radek okna Hodiny: popisek vlevo, [–] hodnota [+] vpravo. */
@Composable
private fun RadekCasu(
    popisek: String,
    hodnota: String,
    aktivni: Boolean,
    onZmena: (Int) -> Unit,
    onKlepnuti: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .alpha(if (aktivni) 1f else 0.38f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(popisek, fontSize = 14.sp, modifier = Modifier.weight(1f))
        TlacitkoCasu("−", aktivni) { onZmena(-1) }
        Box(
            modifier = Modifier
                .width(76.dp)
                .height(40.dp)
                .clickable(enabled = aktivni, onClick = onKlepnuti),
            contentAlignment = Alignment.Center,
        ) {
            Text(hodnota, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
        TlacitkoCasu("+", aktivni) { onZmena(+1) }
    }
}

/** − a + jako u Max hloubka / Max sekund ([MezStepper]). */
@Composable
private fun TlacitkoCasu(znak: String, aktivni: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = aktivni,
        modifier = Modifier.size(width = 44.dp, height = 32.dp),
        contentPadding = PaddingValues(0.dp),
    ) {
        Text(znak, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}
