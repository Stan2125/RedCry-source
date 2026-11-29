package cz.redcry.chess.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cz.redcry.chess.engine.EngineFactory
import cz.redcry.chess.engine.EngineId
import cz.redcry.chess.texty.LocalTexty

// Okno Soupeř (krok U19/A): vyber motoru dlazdicemi, sila Stockfishe
// a predefinovana obtiznost. Nahrazuje rozbalovaci nabidku Motor a radky
// Plna sila / Sila ELO hlavni obrazovky. Nahledy: "Claude outputs/U19/".
// Od U19/B se okno po kazde volbe zavre a tlacitko dole je Zrušit.

/**
 * Okno Soupeř. Vzhled jako okno (i) ([ZaznamDialog]): Dialog se Surface,
 * zaobleni 16 dp, sirka 92 %, obsah se svisle posouva a Zrušit zustava
 * videt. Bez nadpisu okna.
 *
 * Krok U19/B: volba = provest a zavrit. Dlazdice motoru, predvolba
 * a zapnuti Plne sily se provedou a okno zavre volajici (GameScreen).
 * Vypnuti Plne sily a klepnuti na pole Elo nic nenastavi, jen otevrou
 * zadani Elo ([onZadatElo] s predvyplnenou hodnotou); okno se zavre az po
 * potvrzenem zadani. Dokud je okno otevrene, nic se nemeni, takze zavreni
 * bez volby (Zrušit, zpetna sipka, klepnuti vedle - [onZrusit]) nic
 * nevraci.
 *
 * [meze] jsou meze vybraneho motoru [motor]. [eloOslabeniStockfishe] je
 * Elo, na ktere Stockfish spadne po vypnuti Plne sily - pole Elo ho ukazuje
 * sede, kdyz Stockfish bezi na plnou silu nebo neni vybrany.
 */
@Composable
internal fun SouperOkno(
    motor: EngineId,
    meze: MezeHledani,
    eloOslabeniStockfishe: Int?,
    onVyberMotoru: (EngineId) -> Unit,
    /** Zapnuti Plne sily u vybraneho oslabeneho Stockfishe. */
    onPlnaSila: () -> Unit,
    /** Otevrit zadani Elo Stockfishe predvyplnene touto hodnotou. */
    onZadatElo: (Int) -> Unit,
    onPredvolba: (Predvolba) -> Unit,
    onZrusit: () -> Unit,
) {
    val texty = LocalTexty.current
    val aktivni = predvolbaPro(motor, meze)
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
                    DialogNadpis(texty.engine)
                    Spacer(Modifier.height(4.dp))
                    DlazdiceMotoru(
                        motor = motor,
                        meze = meze,
                        eloOslabeniStockfishe = eloOslabeniStockfishe,
                        onVyberMotoru = onVyberMotoru,
                        onPlnaSila = onPlnaSila,
                        onZadatElo = onZadatElo,
                    )

                    Spacer(Modifier.height(20.dp))
                    DialogNadpis(texty.predefinovanaObtiznost)
                    Spacer(Modifier.height(4.dp))
                    Predvolba.entries.forEach { p ->
                        RadekPredvolby(p, vybrana = p == aktivni, onClick = { onPredvolba(p) })
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        texty.poznamkaSouper,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(8.dp))

                TextButton(
                    onClick = onZrusit,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text(texty.zrusit, fontSize = 13.sp)
                }
            }
        }
    }
}

/** Mezera mezi dlazdicemi motoru, vodorovne i svisle. */
private val MEZERA_DLAZDIC = 8.dp

/**
 * Dlazdice motoru ve dvou sloupcich v poradi [EngineFactory.vse]. Posledni
 * (Stockfish) je pres celou sirku a ma pod jmenem ovladani sily. Dvojice
 * v radku jsou stejne vysoke (IntrinsicSize.Min), i kdyz se jedno jmeno
 * pri velkem pismu zalomi.
 */
@Composable
private fun DlazdiceMotoru(
    motor: EngineId,
    meze: MezeHledani,
    eloOslabeniStockfishe: Int?,
    onVyberMotoru: (EngineId) -> Unit,
    onPlnaSila: () -> Unit,
    onZadatElo: (Int) -> Unit,
) {
    val vse = EngineFactory.vse()
    val posledni = vse.last()
    Column(verticalArrangement = Arrangement.spacedBy(MEZERA_DLAZDIC)) {
        vse.dropLast(1).chunked(2).forEach { dvojice ->
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(MEZERA_DLAZDIC),
            ) {
                dvojice.forEach { id ->
                    Dlazdice(
                        id = id,
                        vybrana = id == motor,
                        onClick = { onVyberMotoru(id) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                // Lichy pocet: prazdne misto, at dlazdice nezabere celou radku.
                if (dvojice.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        val vybrany = posledni == motor
        // Nevybrany Stockfish ukazuje svuj vychozi stav: plna sila.
        val plnaSila = !vybrany || meze.elo == null
        Dlazdice(
            id = posledni,
            vybrana = vybrany,
            onClick = { onVyberMotoru(posledni) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (posledni.minElo != null) {
                val eloPriOslabeni = eloOslabeniStockfishe ?: EngineId.VYCHOZI_ELO_OSLABENI
                OvladaniSily(
                    plnaSila = plnaSila,
                    elo = if (plnaSila) eloPriOslabeni else meze.elo,
                    // Krok U19/B: zapnuti se provede, vypnuti jen otevre
                    // zadani Elo (predvyplnene Elo pri oslabeni) - prepinac
                    // zustane zapnuty, dokud se zadani nepotvrdi.
                    onPlnaSila = { zapnuto ->
                        if (zapnuto) onPlnaSila() else onZadatElo(eloPriOslabeni)
                    },
                    onZadatElo = { onZadatElo(meze.elo ?: eloPriOslabeni) },
                )
            }
        }
    }
}

/**
 * Jedna dlazdice: jmeno 16 sp tucne a pod nim sede Elo ([eloVDlazdici]).
 * Vybrana ma primaryContainer, okraj 2 dp primary a vpravo nahore kolecko
 * s fajfkou; misto pro kolecko je vyhrazene u jmena vzdycky, takze jmeno pod
 * fajfku nevjede a pri velkem pismu se zalomi. Nedostupny motor je zasedly
 * a na klepnuti nereaguje.
 */
@Composable
private fun Dlazdice(
    id: EngineId,
    vybrana: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    obsahPod: @Composable () -> Unit = {},
) {
    val texty = LocalTexty.current
    val barvy = MaterialTheme.colorScheme
    val tvar = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .alpha(if (id.dostupny) 1f else 0.38f)
            .clip(tvar)
            .background(if (vybrana) barvy.primaryContainer else barvy.surface)
            .border(
                width = if (vybrana) 2.dp else 1.dp,
                color = if (vybrana) barvy.primary else barvy.outlineVariant,
                shape = tvar,
            )
            .clickable(enabled = id.dostupny, onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = id.label,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                color = barvy.onSurface,
                modifier = Modifier.padding(end = MISTO_NA_FAJFKU),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = eloVDlazdici(eloMotoru(id), texty),
                fontSize = 13.sp,
                lineHeight = 17.sp,
                color = barvy.onSurfaceVariant,
            )
            obsahPod()
        }
        if (vybrana) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 8.dp, end = 8.dp)
                    .size(20.dp)
                    .background(barvy.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = barvy.onPrimary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/** Kolecko 20 dp, odsazeni 8 dp od kraje a mezera pred nim (padding dlazdice je 14). */
private val MISTO_NA_FAJFKU = 20.dp + 8.dp + 4.dp - 14.dp

/**
 * Radek ovladani v dlazdici Stockfishe: Plna sila s prepinacem, vpravo Elo
 * s oramovanym polem. Za plne sily je pole sede a neklikatelne. FlowRow:
 * kdyz se obe skupiny pri velkem pismu nevejdou vedle sebe, Elo spadne pod.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OvladaniSily(
    plnaSila: Boolean,
    elo: Int?,
    onPlnaSila: (Boolean) -> Unit,
    onZadatElo: () -> Unit,
) {
    val texty = LocalTexty.current
    val barvy = MaterialTheme.colorScheme
    val eloAktivni = !plnaSila
    val sedy = barvy.onSurface.copy(alpha = 0.38f)
    Spacer(Modifier.height(10.dp))
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(texty.plnaSila, fontSize = 14.sp, color = barvy.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Switch(checked = plnaSila, onCheckedChange = onPlnaSila)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(texty.eloElo, fontSize = 14.sp, color = if (eloAktivni) barvy.onSurfaceVariant else sedy)
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .widthIn(min = 72.dp)
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (eloAktivni) barvy.surface else barvy.surface.copy(alpha = 0f))
                    .border(
                        1.dp,
                        if (eloAktivni) barvy.outline else barvy.outlineVariant,
                        RoundedCornerShape(8.dp),
                    )
                    .clickable(enabled = eloAktivni, onClick = onZadatElo)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = elo?.toString() ?: "—",
                    fontSize = 16.sp,
                    color = if (eloAktivni) barvy.onSurface else sedy,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Radek predvolby, aspon 40 dp: vlevo misto na fajfku, nazev 15 sp, vpravo
 * sedy popis. Vybrany (ten, ktery vrati [predvolbaPro]) ma fajfku
 * a podbarveni o stupen tmavsi nez povrch okna, zaoblene na celou vysku.
 */
@Composable
private fun RadekPredvolby(predvolba: Predvolba, vybrana: Boolean, onClick: () -> Unit) {
    val texty = LocalTexty.current
    val barvy = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(if (vybrana) barvy.surfaceContainerHighest else barvy.surface.copy(alpha = 0f))
            .clickable(onClick = onClick)
            .padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(28.dp), contentAlignment = Alignment.CenterStart) {
            if (vybrana) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = barvy.onSurface,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Text(
            text = texty.nazevPredvolby(predvolba),
            fontSize = 15.sp,
            lineHeight = 19.sp,
            fontWeight = if (vybrana) FontWeight.Medium else FontWeight.Normal,
            color = barvy.onSurface,
            modifier = Modifier.weight(0.45f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = texty.popisPredvolby(predvolba),
            fontSize = 13.sp,
            lineHeight = 17.sp,
            color = barvy.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.55f),
        )
    }
}
