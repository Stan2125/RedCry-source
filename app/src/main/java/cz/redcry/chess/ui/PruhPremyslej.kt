package cz.redcry.chess.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import cz.redcry.chess.model.PieceType
import cz.redcry.chess.model.Side
import cz.redcry.chess.texty.LocalTexty

// Krok U20/A: velke tlacitko v klidu rozdelene na tri dily. Od U22/A
// [Počítač černými] [Počítač bílými] [Přemýšlet] - hlavni akce vpravo pod
// palcem. Viz docs/POZNAMKY-UI.md.

/** Velikost krale v dilech 2 a 3. */
private val KRAL = 26.dp

/** Mezera mezi kralem a textem. */
private val ZA_KRALEM = 6.dp

/** Vnitrni okraj dilu vlevo a vpravo. */
private val OKRAJ_DILU = 6.dp

/** Nejmensi meritko pisma pri velkem pismu (krok U20/A, "asi do 70 %"). */
internal const val PRUH_MERITKO_NEJMENSI = 0.7f
internal const val PRUH_MERITKO_KROK = 0.05f

/**
 * Meritko pisma, se kterym se text vejde - stejny princip jako [pismoJmena]:
 * zkousi se od 1,0 po [PRUH_MERITKO_KROK] dolu do [PRUH_MERITKO_NEJMENSI].
 * [vejdeSe] dostane meritko a rekne, jestli se text pri nem vejde (zmeri
 * ho volajici). Kdyz se nevejde ani nejmensi, zustane nejmensi. Ciste kvuli
 * JVM testu.
 */
internal fun meritkoPruhu(vejdeSe: (Float) -> Boolean): Float {
    // Po setinach v celych cislech, at krok nebloudi v plovouci carce.
    val nejmensi = Math.round(PRUH_MERITKO_NEJMENSI * 100)
    val krok = Math.round(PRUH_MERITKO_KROK * 100)
    var procent = 100
    while (procent >= nejmensi) {
        val m = procent / 100f
        if (vejdeSe(m)) return m
        procent -= krok
    }
    return nejmensi / 100f
}

/**
 * Pruh v klidu (StavHledani.KLID) na miste velkeho tlacitka: jeden celek ve
 * tvaru tlacitka (konce zaoblene na celou vysku), obrys 1 dp outline, tri
 * stejne siroke dily oddelene carou 1 dp. Dily 1 a 2 jsou vypinace rezimu
 * pocitace ([pocitacHraje]), dil 3 Přemýšlet ve vyplni tlacitka (U22/A;
 * do U21 byl Přemýšlet vlevo). Poradi pro TalkBack je poradi v [Row].
 * [modifier] nese sirku a vysku dnesniho tlacitka.
 */
@Composable
internal fun PruhPremyslej(
    pocitacHraje: Side?,
    onPremyslet: () -> Unit,
    onPocitacHraje: (Side) -> Unit,
    modifier: Modifier = Modifier,
) {
    val texty = LocalTexty.current
    val barvy = MaterialTheme.colorScheme
    val tvar = ButtonDefaults.shape
    val mereni = rememberTextMeasurer()
    val hustota = LocalDensity.current
    val zakladniStyl = LocalTextStyle.current

    BoxWithConstraints(
        modifier = modifier
            .clip(tvar)
            .border(1.dp, barvy.outline, tvar),
    ) {
        val sirkaDilu = maxWidth / 3
        val vyska = maxHeight

        // Styly s meritkem [m]; tytez se meri i kresli.
        fun stylHorni(m: Float) = zakladniStyl.merge(
            TextStyle(fontSize = (12 * m).sp, lineHeight = 1.15.em),
        )
        fun stylDolni(m: Float) = zakladniStyl.merge(
            TextStyle(fontSize = (16 * m).sp, lineHeight = 1.15.em, fontWeight = FontWeight.Medium),
        )
        fun stylPremyslet(m: Float) = zakladniStyl.merge(
            TextStyle(fontSize = (16 * m).sp, fontWeight = FontWeight.Medium),
        )

        // Jedno meritko pro oba vypinace, at jsou stejne velke; kral zustava.
        val (meritkoVypinacu, meritkoPremyslet) = with(hustota) {
            val sirkaTextu = (sirkaDilu - KRAL - ZA_KRALEM - OKRAJ_DILU * 2).roundToPx()
            val vyskaTextu = (vyska - 4.dp).roundToPx()
            fun zmer(text: String, styl: TextStyle) =
                mereni.measure(text, styl, softWrap = false, maxLines = 1).size
            val vypinace = meritkoPruhu { m ->
                listOf(texty.cernymi, texty.bilymi).all { dolni ->
                    val h = zmer(texty.pocitac, stylHorni(m))
                    val d = zmer(dolni, stylDolni(m))
                    maxOf(h.width, d.width) <= sirkaTextu && h.height + d.height <= vyskaTextu
                }
            }
            val premyslet = meritkoPruhu { m ->
                zmer(texty.premyslej, stylPremyslet(m)).width <= (sirkaDilu - OKRAJ_DILU * 2).roundToPx()
            }
            vypinace to premyslet
        }

        Row {
            // Dily 1 a 2: vypinace. Cara jen mezi dily, ne na zaoblenem kraji.
            for ((barva, dolni, popis) in listOf(
                Triple(Side.BLACK, texty.cernymi, texty.pocitacHrajeCernymi),
                Triple(Side.WHITE, texty.bilymi, texty.pocitacHrajeBilymi),
            )) {
                Vypinac(
                    barva = barva,
                    dolni = dolni,
                    popis = popis,
                    zapnuto = pocitacHraje == barva,
                    sirka = sirkaDilu,
                    caraVlevo = barva == Side.WHITE,
                    stylHorni = stylHorni(meritkoVypinacu),
                    stylDolni = stylDolni(meritkoVypinacu),
                    onKlepnuti = { onPocitacHraje(barva) },
                )
            }
            // Dil 3: Přemýšlet, vyplneny jako dnesni tlacitko v klidu.
            // Cara vlevo oddeluje od vypinace bílými (driv ji kreslil vypinac).
            val plne = ButtonDefaults.buttonColors()
            val cara = barvy.outline
            Box(
                modifier = Modifier
                    .width(sirkaDilu)
                    .fillMaxHeight()
                    .background(plne.containerColor)
                    .drawBehind {
                        val w = 1.dp.toPx()
                        drawLine(cara, Offset(w / 2, 0f), Offset(w / 2, size.height), strokeWidth = w)
                    }
                    .clickable(role = Role.Button, onClick = onPremyslet),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = texty.premyslej,
                    style = stylPremyslet(meritkoPremyslet),
                    color = plne.contentColor,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * Dil 1 nebo 2 (do U21 dil 2 nebo 3): kral v barve dilu a dva radky "Počítač" / "černými".
 * Vypnuty bez vyplne s textem primary, zapnuty podbarveny [PODBARVENI_ZAPNUTO]
 * (ve tmavem tematu primaryContainer) s textem onPrimaryContainer. S [caraVlevo]
 * vlevo cara 1 dp outline - oddeleni dilu (prvni dil u zaobleneho kraje ji nema).
 */
@Composable
private fun Vypinac(
    barva: Side,
    dolni: String,
    popis: String,
    zapnuto: Boolean,
    sirka: Dp,
    caraVlevo: Boolean,
    stylHorni: TextStyle,
    stylDolni: TextStyle,
    onKlepnuti: () -> Unit,
) {
    val barvy = MaterialTheme.colorScheme
    val cara = barvy.outline
    val barvaTextu = if (zapnuto) barvy.onPrimaryContainer else barvy.primary
    // Svetle tema: primaryContainer je od pozadi skoro k nerozeznani, proto
    // konstanta z nahledu. Tmave tema: primaryContainer je od pozadi
    // odlisny dost a k onPrimaryContainer patri (svetla konstanta by se
    // svetlym textem nesla cist).
    val podbarveni = if (barvy.background.luminance() > 0.5f) PODBARVENI_ZAPNUTO else barvy.primaryContainer
    Row(
        modifier = Modifier
            .width(sirka)
            .fillMaxHeight()
            .background(if (zapnuto) podbarveni else Color.Transparent)
            .drawBehind {
                if (caraVlevo) {
                    val w = 1.dp.toPx()
                    drawLine(cara, Offset(w / 2, 0f), Offset(w / 2, size.height), strokeWidth = w)
                }
            }
            .toggleable(value = zapnuto, role = Role.Switch, onValueChange = { onKlepnuti() })
            .semantics { contentDescription = popis }
            .padding(horizontal = OKRAJ_DILU),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Kral jako na desce: tataz cesta i obrys (drawPiece z BoardCanvas).
        Canvas(Modifier.size(KRAL)) {
            drawPiece(PieceType.KING, barva, x = 0f, y = 0f, cell = size.minDimension)
        }
        Spacer(Modifier.width(ZA_KRALEM))
        // Text cte popis vypinace, ne radky zvlast.
        Column(Modifier.clearAndSetSemantics { }) {
            Text(text = LocalTexty.current.pocitac, style = stylHorni, color = barvaTextu, maxLines = 1, softWrap = false)
            Text(text = dolni, style = stylDolni, color = barvaTextu, maxLines = 1, softWrap = false)
        }
    }
}
