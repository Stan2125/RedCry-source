package cz.redcry.chess.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.em
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.redcry.chess.engine.EngineId
import cz.redcry.chess.texty.LocalTexty

// Ovladani motoru: karta Soupeř, meze hledani a jejich zadani cislem.
// Vzniklo v kroku R1 presunem z GameScreen.kt. Sila Elo (SilaBlok) a vyber
// motoru nabidkou jsou od kroku U19/A v okne Soupeř (SouperOkno.kt). Od
// kroku U21/A karta Soupeř misto bloku Soupeř (EngineBlok).

/** Krok U21/A: zaobleni ramecku karty Soupeř, jako OutlinedTextField. */
private val ZAOBLENI_KARTY = 12.dp

/** Krok U21/A: odsazeni obsahu karty zleva a zprava, sipka. */
private val KARTA_VLEVO = 18.dp
private val KARTA_VPRAVO = 14.dp
private val SIPKA_KARTY = 24.dp
private val ZA_JMENEM = 8.dp

/** Krok U21/A: popisek v horni care - od rohu a vnitrni okraj jeho pozadi. */
private val POPISEK_OD_ROHU = 12.dp
private val POPISEK_OKRAJ = 4.dp

/** Krok U21/A: radky 2 a 3 karty, vychozi a nejmensi pismo v sp. */
private const val PISMO_RADKU_VYCHOZI = 13f
private const val PISMO_RADKU_NEJMENSI = 9f

/**
 * Karta Soupeř (krok U21/A, nahradila blok Soupeř z U19/A): obrysovy
 * ramecek jako OutlinedTextField, v preruseni horni cary popisek „Soupeř“
 * na barve pozadi obrazovky. Uvnitr jmeno motoru se sipkou a pod nim
 * [popis] - 2. a 3. radek z [popisSoupere].
 *
 * Klepnuti kamkoli otevre okno Soupeř ([onOtevrit]), jen kdyz [odemceno]
 * (KLID). Zamcena karta sipku nekresli, ale misto pro ni zustava, takze se
 * jmeno nepohne.
 *
 * Vyska je pevna ([modifier] nese [Navrh.KARTA]). Jmeno se pri nedostatku
 * sirky zmensuje jako driv ([pismoJmena], 17 -> 12 sp, pak vypustka).
 * Radky 2 a 3 jsou jednoradkove s vypustkou; kdyby se tri radky nevesly na
 * vysku, zmensi se i ony (13 sp dolu po 0,5, nejvys do 9 sp).
 *
 * Obsah je svisle na stredu mista pod popiskem: nahore se vynecha polovina
 * vysky popisku (o tolik popisek do karty zasahuje), dole 4 dp. Pri pismu
 * 1,0 je to proti stredu karty posun o necele 2 dp.
 */
@Composable
internal fun KartaSouper(
    engineName: String,
    popis: PopisSoupere,
    odemceno: Boolean,
    onOtevrit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texty = LocalTexty.current
    val barvy = MaterialTheme.colorScheme
    val mereni = rememberTextMeasurer()
    val hustota = LocalDensity.current
    val zakladniStyl = LocalTextStyle.current
    val tvar = RoundedCornerShape(ZAOBLENI_KARTY)

    // Vlastni vyska radku (1,2 em): vychozi bodyLarge ma 24 sp i pro 13 sp
    // pismo a tri radky by se do karty nevesly.
    val stylPopisku = zakladniStyl.merge(TextStyle(fontSize = 12.sp, lineHeight = 1.2.em))
    fun stylJmena(sp: Float) = zakladniStyl.merge(
        TextStyle(fontSize = sp.sp, lineHeight = 1.2.em, fontWeight = FontWeight.Medium),
    )
    fun stylRadku(sp: Float) = zakladniStyl.merge(TextStyle(fontSize = sp.sp, lineHeight = 1.2.em))

    BoxWithConstraints(modifier = modifier) {
        val vyskaPopisku = mereni.measure(texty.souper, stylPopisku, maxLines = 1).size.height
        val pulPopisku = with(hustota) { (vyskaPopisku / 2).toDp() }
        val radky = listOfNotNull(popis.radek2, popis.radek3)

        val (pismo, pismoRadku) = with(hustota) {
            val sirkaObsahu = (maxWidth - KARTA_VLEVO - KARTA_VPRAVO).roundToPx()
            val pismo = pismoJmena(
                sirkaPopisku = 0,
                mezera = 0,
                sirkaZaJmenem = (ZA_JMENEM + SIPKA_KARTY).roundToPx(),
                sirkaRadku = sirkaObsahu,
                sirkaJmena = { sp ->
                    mereni.measure(engineName, stylJmena(sp), softWrap = false, maxLines = 1).size.width
                },
            )
            val vyskaJmena = maxOf(
                mereni.measure(engineName, stylJmena(pismo.velikostSp), maxLines = 1).size.height,
                SIPKA_KARTY.roundToPx(),
            )
            val misto = (maxHeight - 2.dp - pulPopisku - 4.dp).roundToPx()
            var sp = PISMO_RADKU_VYCHOZI
            while (sp > PISMO_RADKU_NEJMENSI) {
                val vyskaRadku = radky.sumOf { mereni.measure(it, stylRadku(sp), maxLines = 1).size.height }
                if (vyskaJmena + vyskaRadku <= misto) break
                sp -= PISMO_JMENA_KROK
            }
            pismo to sp
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(tvar)
                .border(1.dp, barvy.outline, tvar)
                .clickable(enabled = odemceno, role = Role.Button, onClick = onOtevrit)
                .semantics {
                    contentDescription = (listOf(texty.souper, engineName) + radky).joinToString(", ")
                }
                .padding(start = KARTA_VLEVO, end = KARTA_VPRAVO, top = pulPopisku, bottom = 4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            // Cte se popis karty, ne radky zvlast.
            Column(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = engineName,
                        style = stylJmena(pismo.velikostSp),
                        color = barvy.primary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(ZA_JMENEM))
                    if (odemceno) {
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = null,
                            modifier = Modifier.size(SIPKA_KARTY),
                            tint = barvy.primary,
                        )
                    } else {
                        // Stejne misto jako sipka: jmeno se nepohne.
                        Spacer(Modifier.size(SIPKA_KARTY))
                    }
                }
                for (radek in radky) {
                    Text(
                        text = radek,
                        style = stylRadku(pismoRadku),
                        color = barvy.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Popisek v preruseni horni cary: stred na care, pod nim pozadi
        // obrazovky (Scaffold ho kresli barvou background, i v tmavem tematu).
        Text(
            text = texty.souper,
            style = stylPopisku,
            color = barvy.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset { IntOffset(POPISEK_OD_ROHU.roundToPx(), -vyskaPopisku / 2) }
                .background(barvy.background)
                .padding(horizontal = POPISEK_OKRAJ)
                .clearAndSetSemantics { },
        )
    }
}

/** Vychozi a nejmensi velikost pisma jmena motoru (karta Soupeř, U21/A) a krok zmensovani, v sp. */
internal const val PISMO_JMENA_VYCHOZI = 17f
internal const val PISMO_JMENA_NEJMENSI = 12f
internal const val PISMO_JMENA_KROK = 0.5f

/**
 * Velikost pisma jmena motoru (od U21/A na karte Soupeř). [nejvetsiSirka]
 * je misto, ktere na jmeno zbyva (px); pri [vypustka] se jmeno do nej zkrati.
 */
internal data class PismoJmena(val velikostSp: Float, val vypustka: Boolean, val nejvetsiSirka: Int)

/**
 * Krok L6/B: jake pismo dostane jmeno motoru, aby se do radku vesel popisek
 * [sirkaPopisku], mezera [mezera], jmeno a za nim [sirkaZaJmenem] (na karte
 * Soupeř mezera a sipka)? Vse v pixelech. Zkousi se od [vychozi] po 0,5 sp
 * dolu do [nejmensi]; kdyz se nevejde ani ta, zustane s vypustkou.
 * [sirkaJmena] vrati namerenou sirku jmena pro danou velikost v sp. Do U21/A
 * radek Soupeř s 13 -> 10 sp, od U21/A karta s 17 -> 12 sp. Ciste kvuli
 * JVM testu, vzor [vejdeSeVedle].
 */
internal fun pismoJmena(
    sirkaPopisku: Int,
    mezera: Int,
    sirkaZaJmenem: Int,
    sirkaRadku: Int,
    vychozi: Float = PISMO_JMENA_VYCHOZI,
    nejmensi: Float = PISMO_JMENA_NEJMENSI,
    sirkaJmena: (Float) -> Int,
): PismoJmena {
    val misto = sirkaRadku - sirkaPopisku - mezera - sirkaZaJmenem
    var sp = vychozi
    while (sp >= nejmensi) {
        if (sirkaJmena(sp) <= misto) return PismoJmena(sp, vypustka = false, nejvetsiSirka = misto)
        sp -= PISMO_JMENA_KROK
    }
    return PismoJmena(nejmensi, vypustka = true, nejvetsiSirka = misto.coerceAtLeast(0))
}

/**
 * Max hloubka a pod ni Max sekund, kazda s popiskem nad stepperem. Hledani
 * skonci na te z mezi, ktera prijde driv.
 *
 * Krok U21/A: dolni cast praveho sloupce pod CZ a (i). Spodek tlacitek Max
 * sekund je [Navrh.POD_SEKUNDAMI] nad radou tlacitek, Max hloubka stoji mezi
 * CZ/(i) a Max sekund se stejnymi mezerami nahore i dole (pruzne mezery
 * se stejnou vahou). Oba bloky maji tutez skladbu (popisek 40, mezera 16,
 * stepper 68); do U21 byla mezera u Max sekund 11.
 *
 * Tlacitka zustavaji klikatelna i na kraji rozsahu: mez si nese motor sam
 * (hloubka) nebo RedCry (sekundy) a ViewModel na kraji rekne, jaka je.
 * Zamceny sloupec je jen ten za beziciho nebo dobihajiciho hledani.
 *
 * Dlazdice "Hloubka" ukazuje DOSAZENOU hloubku, tenhle sloupec NASTAVENOU
 * mez. Proto se popisek jmenuje "Max hloubka" a ne "Hloubka".
 */
@Composable
internal fun MezeSloupec(
    n: Navrh,
    maxHloubka: Int,
    maxSekund: Int,
    odemceno: Boolean,
    onHloubkaZmena: (Int) -> Unit,
    onSekundyZmena: (Int) -> Unit,
    onZadat: (ZadavanaMez) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Pruzna mezera nad kazdym blokem je pri pismu 1,0 asi 58 px navrhu;
    // nadpis (U18/A) smi pri velkem pismu narust nahoru nejvys o 40.
    val mistoNad = n.px(40)
    Column(modifier = modifier) {
        Spacer(Modifier.weight(1f))
        MezPopisek(n, LocalTexty.current.maxHloubka, mistoNad = mistoNad)
        Spacer(Modifier.height(n.px(16)))
        MezStepper(
            n = n,
            hodnota = maxHloubka.toString(),
            odemceno = odemceno,
            onZmena = onHloubkaZmena,
            onKlepnuti = { onZadat(ZadavanaMez.HLOUBKA) },
        )
        Spacer(Modifier.weight(1f))
        MezPopisek(n, LocalTexty.current.maxSekund, mistoNad = mistoNad)
        Spacer(Modifier.height(n.px(16)))
        MezStepper(
            n = n,
            // Nula je "bez omezeni". Znak nekonecna rekne totez a vejde se
            // do tehoz mista jako dvojciferne cislo.
            hodnota = if (maxSekund == EngineId.BEZ_OMEZENI) "∞" else maxSekund.toString(),
            odemceno = odemceno,
            onZmena = onSekundyZmena,
            onKlepnuti = { onZadat(ZadavanaMez.SEKUNDY) },
        )
        Spacer(Modifier.height(n.px(Navrh.POD_SEKUNDAMI)))
    }
}

/**
 * Nadpis meze nad stepperem v miste vysokem 40 px navrhu.
 *
 * Krok U18/A: radek textu (lineHeight 21 sp z bodyLarge) je i pri pismu 1,0
 * vyssi nez misto a Text ho orizne dole - pri 1,0 to neni videt, pri 1,3
 * ano. Misto zustava 40 px (nic pod nim se nepohne). Kdyz je text vyssi nez
 * pri pismu 1,0, neorizne se a posune se nahoru o ten rozdil
 * ([posunNadpisu]), nejvys o mezeru [mistoNad] nad nim: spodek textu je pak
 * tam, kde byl pri 1,0, a nadpis roste do mezery nad sebou. Pri pismu 1,0 je
 * posun nula a Text je presne jako pred U18 (zadny modifikator).
 */
@Composable
private fun MezPopisek(n: Navrh, text: String, mistoNad: Dp) {
    val mereni = rememberTextMeasurer()
    val hustota = LocalDensity.current
    val styl = LocalTextStyle.current.merge(TextStyle(fontSize = 13.sp))
    val posun = posunNadpisu(
        vyskaTextu = mereni.measure(text, styl, maxLines = 1).size.height,
        vyskaPri10 = mereni.measure(text, styl, maxLines = 1, density = Density(hustota.density, 1f)).size.height,
        mistoNad = with(hustota) { mistoNad.roundToPx() },
    )
    Box(modifier = Modifier.height(n.px(40)), contentAlignment = Alignment.CenterStart) {
        Text(
            text,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = if (posun == 0) Modifier else Modifier
                .wrapContentHeight(align = Alignment.Top, unbounded = true)
                .offset { IntOffset(0, -posun) },
        )
    }
}

/**
 * Krok U18/A: o kolik pixelu posunout nadpis meze nahoru. Rozdil vysky
 * textu proti pismu 1,0, ne zaporny a nejvys [mistoNad]. Ciste kvuli JVM
 * testu.
 */
internal fun posunNadpisu(vyskaTextu: Int, vyskaPri10: Int, mistoNad: Int): Int =
    (vyskaTextu - vyskaPri10).coerceIn(0, maxOf(0, mistoNad))

/** Minus, cislo a plus: 96 + 10 + 88 + 10 + 96 px, vyska 68 px. */
@Composable
private fun MezStepper(
    n: Navrh,
    hodnota: String,
    odemceno: Boolean,
    onZmena: (Int) -> Unit,
    onKlepnuti: () -> Unit,
) {
    Row(
        modifier = Modifier.height(n.px(68)),
        horizontalArrangement = Arrangement.spacedBy(n.px(10)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MezButton(n, "−", odemceno) { onZmena(-1) }
        // Klepnuti na cislo otevre dialog s textovym polem - k 900 by
        // se jinak po krocich klepalo dlouho. Zamcene je ve stejnych
        // situacich jako tlacitka vedle.
        // Pevna sirka, aby prechod z jednociferne na trojcifernou
        // neposunul tlacitka. Zaroven je to plocha pro klepnuti, pres celou
        // vysku stepperu.
        Box(
            modifier = Modifier
                .width(n.px(88))
                .fillMaxHeight()
                .clickable(enabled = odemceno, onClick = onKlepnuti),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = hodnota,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (odemceno) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        MezButton(n, "+", odemceno) { onZmena(+1) }
    }
}

/**
 * Ktera mez se zadava cislem v [ZadaniMezeDialog]. ELO bylo od kroku S6
 * do U19/B; zadani Elo z okna Soupeř ma vlastni stav v GameScreen.
 */
internal enum class ZadavanaMez { HLOUBKA, SEKUNDY }

/**
 * Zadani meze cislem. Text se predava ViewModelu tak, jak je - orez do mezi
 * a hlasky o nem dela on, at na to jde napsat JVM test. Dialog se po
 * potvrzeni zavre vzdycky: hlaska o orezu nebo o necislu jde do Snackbaru,
 * ktery by pod otevrenym dialogem nebyl videt.
 *
 * Pole zacina s aktualni hodnotou oznacenou celou, takze prvni cislice ji
 * prepise a Hotovo bez psani nic nezmeni.
 */
@Composable
internal fun ZadaniMezeDialog(
    nadpis: String,
    rozsah: String,
    hodnota: Int,
    onPotvrdit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val texty = LocalTexty.current
    val puvodni = hodnota.toString()
    var pole by remember {
        mutableStateOf(TextFieldValue(puvodni, selection = TextRange(0, puvodni.length)))
    }
    val fokus = remember { FocusRequester() }
    LaunchedEffect(Unit) { fokus.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(nadpis) },
        text = {
            OutlinedTextField(
                value = pole,
                onValueChange = { pole = it },
                label = { Text(rozsah) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { onPotvrdit(pole.text) }),
                modifier = Modifier.focusRequester(fokus),
            )
        },
        confirmButton = {
            TextButton(onClick = { onPotvrdit(pole.text) }) { Text(texty.nastavit) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(texty.zrusit) }
        },
    )
}

@Composable
private fun MezButton(n: Navrh, znak: String, odemceno: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = odemceno,
        // depthMinus, depthPlus: 96 x 68 px.
        modifier = Modifier.size(width = n.px(96), height = n.px(68)),
        contentPadding = PaddingValues(0.dp),
    ) {
        Text(znak, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}
