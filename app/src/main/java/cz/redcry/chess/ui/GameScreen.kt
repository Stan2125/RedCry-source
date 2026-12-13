package cz.redcry.chess.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import cz.redcry.chess.analyza.Cislovani
import cz.redcry.chess.engine.EngineId
import cz.redcry.chess.model.Side
import cz.redcry.chess.pgn.navrhJmenaSouboru
import cz.redcry.chess.texty.LocalTexty
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Tlacitko "Hraj nejlepsi". Zamerne mimo schema motivu: na miste Premyslej
 * se objevi za hledani a musi byt na prvni pohled jine - stisk totiz zahraje
 * tah. Do kroku 18 stalo vedle cerveneho Zastav.
 */
internal val FIALOVA = Color(0xFF7B1FA2)

/**
 * Krok U20/A: podbarveni zapnuteho vypinace "Počítač černými/bílými"
 * v pruhu Přemýšlet ([PruhPremyslej]), barva z nahledu. Mimo schema
 * motivu: primaryContainer (#EADDFF) je od pozadi (#FEF7FF) odlisny jen
 * malo a zapnuty dil by se od vypnuteho skoro nelisil.
 */
internal val PODBARVENI_ZAPNUTO = Color(0xFFDCCEF5)

/**
 * Typ, pod kterym se uklada partie. Pri NACITANI se schvalne nepouziva:
 * spousta spravcu souboru `application/x-chess-pgn` nezna a soubor by pod
 * timhle filtrem vubec neukazala. Tam se proto posila zastupny typ,
 * ktery projde vsim.
 */
internal const val TYP_PGN = "application/x-chess-pgn"

/**
 * Jedina cesta pro hlasky, at uz prijdou z ViewModelu nebo od souboroveho
 * dialogu. Cerstva nahradi tu predchozi, at se necekaji fronty.
 *
 * dismiss() na zacatku zabere jen u hlasek z jine korutiny (nacteni,
 * ulozeni). Hlasky z ViewModelu chodi jednou korutinou za sebou, tam frontu
 * rusi az collectLatest v GameScreen - viz komentar tam.
 */
private suspend fun ukazHlasku(
    host: SnackbarHostState,
    text: String,
    a11y: AccessibilityManager?,
) {
    host.currentSnackbarData?.dismiss()
    // Delka podle textu (U11), ale prepoctena pres AccessibilityManager:
    // vychozi SnackbarDuration.Short se podle nastaveni pristupnosti
    // v Androidu ("Cas na reakci") prodluzuje a vlastni casovac by to jinak
    // obesel. Bez spravce pristupnosti (napr. v nahledu) plati zaklad.
    val zaklad = trvaniHlasky(text)
    val ms = a11y?.calculateRecommendedTimeoutMillis(
        zaklad, containsIcons = false, containsText = true, containsControls = false,
    ) ?: zaklad
    // Indefinite + vlastni timeout: preruseni showSnackbar hlasku
    // z obrazovky sunda, stejne jako dismiss() klepnutim nebo pretazenim.
    withTimeoutOrNull(ms) {
        host.showSnackbar(text, duration = SnackbarDuration.Indefinite)
    }
}

@Composable
fun GameScreen(viewModel: GameViewModel = viewModel(factory = GameViewModelFactory)) {
    // Krok J1: texty cele obrazovky. Od J2 podle jazyka ze stavu ViewModelu.
    val jazyk = viewModel.state.collectAsStateWithLifecycle().value.jazyk
    CompositionLocalProvider(LocalTexty provides jazyk.texty) {
        ObrazovkaHry(viewModel)
    }
}

/**
 * Krok U24/A: aplikace na pozadi (ON_STOP) hodiny zastavi, navrat
 * (ON_START) je pusti. Je to jina pauza nez klepnuti na hodiny, viz
 * [GameViewModel.onPopredi].
 */
@Composable
private fun HodinyEfekty(viewModel: GameViewModel) {
    val vlastnik = LocalLifecycleOwner.current
    DisposableEffect(vlastnik, viewModel) {
        val pozorovatel = LifecycleEventObserver { _, udalost ->
            when (udalost) {
                Lifecycle.Event.ON_STOP -> viewModel.onPopredi(false)
                Lifecycle.Event.ON_START -> viewModel.onPopredi(true)
                else -> Unit
            }
        }
        vlastnik.lifecycle.addObserver(pozorovatel)
        onDispose { vlastnik.lifecycle.removeObserver(pozorovatel) }
    }
}

@Composable
private fun ObrazovkaHry(viewModel: GameViewModel) {
    val texty = LocalTexty.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Zvlast, ne ze state: tika jen dokud ho obrazovka sbira, viz
    // GameViewModel.sekundyHledani.
    val sekundyHledani by viewModel.sekundyHledani.collectAsStateWithLifecycle(null)
    val snackbarHostState = remember { SnackbarHostState() }
    var zaznamOtevren by remember { mutableStateOf(false) }
    // Ktera z obou mezi se prave zadava cislem; null = dialog zavreny.
    var zadavanaMez by remember { mutableStateOf<ZadavanaMez?>(null) }
    // Krok U19/A: okno Soupeř. Otevreni a zavreni samo nic nemeni.
    var souperOtevren by remember { mutableStateOf(false) }
    // Krok U24/B: okno Hodiny a zive casy hodin (tik jen kdyz bezi).
    var hodinyOtevreny by remember { mutableStateOf(false) }
    val casyHodin by viewModel.casyHodin.collectAsStateWithLifecycle(null)
    // Krok U19/B: zadani Elo Stockfishe z okna Soupeř, hodnota je
    // predvyplneni; null = zadani zavrene.
    var zadaniEloSouper by remember { mutableStateOf<Int?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val a11y = LocalAccessibilityManager.current

    // Krok A1/B: soubory analyzy. Do ViewModelu jednou a uz se nenuluje -
    // ViewModel prezije Activity a bezici analyza by pri zapisu narazila
    // na null.
    val ulozisteAnalyzy = remember(viewModel) {
        (viewModel.analyza.uloziste as? UlozisteAnalyzyAndroid)
            ?: UlozisteAnalyzyAndroid(context).also { viewModel.analyza.uloziste = it }
    }
    // Spustit bez vybrane slozky nejdriv otevre vyber; tohle pak spusti.
    var cekajiciSpusteni by remember { mutableStateOf<SpusteniAnalyzy?>(null) }
    val vyberSlozky = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            ulozisteAnalyzy.nastavSlozku(uri)
            viewModel.analyza.onSlozkaZmenena()
        } else {
            cekajiciSpusteni = null
        }
    }
    val slozkaAnalyzy = state.analyza?.okno?.slozka
    LaunchedEffect(slozkaAnalyzy) {
        val s = cekajiciSpusteni ?: return@LaunchedEffect
        if (slozkaAnalyzy == null) return@LaunchedEffect
        cekajiciSpusteni = null
        viewModel.analyza.onSpustit(s.motor, s.sekundy, s.odTahu, s.doTahu)
    }
    AnalyzaEfekty(viewModel, bezi = state.analyza?.bezi == true)
    HodinyEfekty(viewModel)

    LaunchedEffect(viewModel) {
        // collectLatest, ne collect (U11): s collect se dalsi hlaska vzala
        // az po dobehnuti predchozi, takze 3x rychle <- drzelo "Zacatek
        // partie." 6 s misto 2 s (zmereno na emulatoru). Nova
        // hlaska predchozi ukazHlasku zrusi a tim ji sunda z obrazovky.
        viewModel.messages.collectLatest { message ->
            ukazHlasku(snackbarHostState, message, a11y)
        }
    }

    // MainActivity je ComponentActivity, takze staci tyhle dva launchery tady
    // a do aktivity se nic dopisovat nemusi. Oprávnění k úložišti SAF
    // nepotrebuje, do manifestu proto nepribylo nic.
    //
    // Uri ani contentResolver se do ViewModelu NEDOSTANOU - dostane a vrati
    // jen cisty String. Diky tomu zustava cely testovatelny v JVM.
    val nacist = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use {
                            it.readBytes().toString(Charsets.UTF_8)
                        }
                    }.getOrNull()
                }
                when {
                    text == null -> ukazHlasku(snackbarHostState, texty.souborNeslPrecist, a11y)
                    // Kdyz nacteni neprojde cele, hlasku o tom uz poslal
                    // ViewModel sam a rekl v ni, u ktereho tahu to spadlo.
                    viewModel.nactiPgn(text) -> ukazHlasku(snackbarHostState, texty.partieNactena, a11y)
                }
            }
        }
    }

    val ulozit = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(TYP_PGN)
    ) { uri ->
        if (uri != null) {
            // Slozeni retezce je prace na mikrosekundy a musi se stat driv,
            // nez se uzivatel stihne pohnout po desce; mimo hlavni vlakno jde
            // az sam zapis.
            val text = viewModel.exportPgn()
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        // "wt" = zkrátit; bez nej by pri prepisu delsiho
                        // souboru zustal na konci ocasek stareho obsahu.
                        val proud = context.contentResolver.openOutputStream(uri, "wt")
                            ?: error("outputStream je null")
                        proud.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    }.isSuccess
                }
                ukazHlasku(
                    snackbarHostState,
                    if (ok) texty.partieUlozena else texty.souborNeslUlozit,
                    a11y,
                )
            }
        }
    }

    Scaffold(
        // Hlaska dole zakryva radu tlacitek, proto jde zavrit klepnutim
        // i pretazenim do strany, obema smery (U11).
        // Krok A1/B: pod hlaskou pruh analyzy - hlaska vyjede nad nim,
        // takze ho nikdy nezakryje ani nezrusi.
        snackbarHost = {
            Column {
            SnackbarHost(snackbarHostState) { data ->
                // key(data): stav pretazeni se nesmi prenest na dalsi hlasku,
                // jinak by nova vyjela uz odsunuta.
                key(data) {
                    val swipe = rememberSwipeToDismissBoxState(
                        confirmValueChange = { hodnota ->
                            if (hodnota != SwipeToDismissBoxValue.Settled) data.dismiss()
                            true
                        },
                    )
                    SwipeToDismissBox(state = swipe, backgroundContent = {}) {
                        Snackbar(
                            snackbarData = data,
                            modifier = Modifier.clickable(
                                onClickLabel = texty.zavritHlasku,
                            ) { data.dismiss() },
                        )
                    }
                }
            }
            state.analyza?.pruh?.let { PruhAnalyzy(it, viewModel.analyza::onPrerusDotaz) }
            }
        },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        // Krok U5: rozvrzeni podle docs/navrhy/redcry-layout-v3.json. Bez
        // rolovani - vsechno se vejde na obrazovku, viz [Navrh].
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val n = Navrh.pro(maxWidth, maxHeight)
            Column(modifier = Modifier.width(n.px(Navrh.OBSAH))) {
                Spacer(Modifier.height(n.px(Navrh.NAHORE)))

                BoardCanvas(
                    position = state.position,
                    selected = state.selected,
                    targets = state.targets,
                    flipped = state.flipped,
                    onSquareClick = viewModel::onSquareClick,
                    posledniTah = state.posledniTah,
                    krokyDesky = state.krokyDesky,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(n.deska)
                        .border(1.dp, Color(0xFF808080)),
                )

                Spacer(Modifier.height(n.px(Navrh.MEZERA_TAH)))

                // Box, ne Row se SpaceBetween (krok U12/B): Hodnota ma stat
                // uprostred radku, ne uprostred mezery mezi levym a pravym
                // textem, ktere jsou ruzne siroke.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(n.px(Navrh.TAH)),
                ) {
                    val vlevo = Modifier.align(Alignment.CenterStart)
                    val hodiny = state.hodiny
                    // Krok U24/B: s hodinami bily vlevo a cerny vpravo (nezavisle
                    // na otoceni desky), uprostred Hodnota, se skrytou hodnotou
                    // Tah. Na tahu ukazuje plna pilulka, "Na tahu" odpada. Na
                    // konci partie radek jako bez hodin.
                    if (hodiny != null && state.konecPartie == null) {
                        val pilulka = Modifier.height(n.px(Navrh.TAH - 16))
                        val pismo = PISMO_HODIN
                        PilulkaHodin(
                            Side.WHITE, casyHodin?.first ?: hodiny.bilyMs, hodiny, pismo,
                            onClick = viewModel::onPauzaHodin,
                            modifier = pilulka.align(Alignment.CenterStart),
                        )
                        if (state.ukazovatHodnotu) {
                            LabelledValue(
                                texty.hodnota,
                                formatujSkoreKratce(state.skoreCp, texty),
                                Modifier.align(Alignment.Center),
                            )
                        } else {
                            LabelledValue(
                                texty.tah,
                                state.position.fullmoveNumber.toString(),
                                Modifier.align(Alignment.Center),
                            )
                        }
                        PilulkaHodin(
                            Side.BLACK, casyHodin?.second ?: hodiny.cernyMs, hodiny, pismo,
                            onClick = viewModel::onPauzaHodin,
                            modifier = pilulka.align(Alignment.CenterEnd),
                        )
                    } else {
                    // Konec partie trvale v radku, ne Snackbarem: ten zmizi a na
                    // desce by pak nic nerikalo, proc se neda tahnout.
                    when (state.konecPartie) {
                        KonecPartie.MAT_VYHRAL_BILY -> LabelledValue(texty.konecMat, texty.vyhravaBily, vlevo)
                        KonecPartie.MAT_VYHRAL_CERNY -> LabelledValue(texty.konecMat, texty.vyhravaCerny, vlevo)
                        KonecPartie.PAT -> LabelledValue(texty.konecPat, texty.remiza, vlevo)
                        KonecPartie.REMIZA_50 -> LabelledValue(texty.konecRemiza, texty.pravidlo50Tahu, vlevo)
                        KonecPartie.REMIZA_OPAKOVANIM -> LabelledValue(texty.konecRemiza, texty.trojiOpakovani, vlevo)
                        null -> LabelledValue(
                            texty.naTahu,
                            if (state.position.sideToMove == Side.WHITE) texty.bily else texty.cerny,
                            vlevo,
                            // Krok J2: "White to move" - strana pred popiskem.
                            hodnotaPrvni = texty.naTahuZaStranou,
                        )
                    }
                    // Totez skore jako Hodnoceni v okne (i), jen kratce. Na konci
                    // partie ne: text konce je dlouhy a hodnota uz nic nerika.
                    // Krok U23: ani se skrytou hodnotou.
                    if (state.konecPartie == null && state.ukazovatHodnotu) {
                        LabelledValue(
                            texty.hodnota,
                            formatujSkoreKratce(state.skoreCp, texty),
                            Modifier.align(Alignment.Center),
                        )
                    }
                    LabelledValue(
                        texty.tah,
                        state.position.fullmoveNumber.toString(),
                        Modifier.align(Alignment.CenterEnd),
                    )
                    }
                }

                Spacer(Modifier.height(n.px(Navrh.MEZERA_PREMYSLEJ)))

                // Za hledani je jen jedno tlacitko pres celou sirku: fialove Hraj
                // nejlepsi s odpoctem. Cervene Zastav od kroku 18 neni - tah se
                // uz zahodit neda, jen zahrat driv.
                //
                // Dobihajici hledani vypada zamcene, ale zmacknout se da: vypnute
                // tlacitko na dotykaku nerekne, proc nejde zmacknout, a ViewModel
                // na stisk odpovi hlaskou o dobihani. Tataz uvaha jako u sipek.
                val premyslejModifier = Modifier
                    .fillMaxWidth()
                    .height(n.px(Navrh.PREMYSLEJ))
                if (state.stavHledani == StavHledani.HLEDA) {
                    Button(
                        onClick = viewModel::onHrajNejlepsi,
                        colors = ButtonDefaults.buttonColors(containerColor = FIALOVA),
                        modifier = premyslejModifier,
                    ) {
                        Text(
                            // Uplynuly cas, ne zbyvajici: pri max sekund = 0
                            // (bez omezeni) by odpocet nemel od ceho odcitat.
                            text = sekundyHledani?.let { texty.hrajNejlepsiSekundy(it) } ?: texty.hrajNejlepsi,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                } else if (state.stavHledani == StavHledani.KLID) {
                    // Krok U20/A: v klidu trojdilny pruh na miste tlacitka,
                    // [Přemýšlet] [Počítač černými] [Počítač bílými].
                    PruhPremyslej(
                        pocitacHraje = state.pocitacHraje,
                        onPremyslet = viewModel::onThinkClick,
                        onPocitacHraje = viewModel::onPocitacHraje,
                        modifier = premyslejModifier,
                    )
                } else {
                    val dobiha = state.stavHledani == StavHledani.DOBIHA_ZAHRAT
                    // Za analyzy (A1/B) sede jako pri dobihani, ale text
                    // zustava; stisk rekne "Probíhá analýza partie."
                    val sede = dobiha || state.stavHledani == StavHledani.ANALYZA
                    Button(
                        onClick = viewModel::onThinkClick,
                        colors = if (sede) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            ButtonDefaults.buttonColors()
                        },
                        modifier = premyslejModifier,
                    ) {
                        Text(
                            text = if (dobiha) texty.dobiha else texty.premyslej,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }

                Spacer(Modifier.height(n.px(Navrh.MEZERA_DLAZDICE)))

                // Krok U21/A: od dlazdic po radu tlacitek dva sloupce siroke
                // jako dlazdice. Vlevo Nejlepsi tah, Hloubka a karta Soupeř,
                // vpravo CZ a (i), Max hloubka a Max sekund. Vyska bloku je
                // pevna (BLOK_OVLADANI), takze rada tlacitek zustava na miste
                // a prepnuti motoru ani velke pismo nic neposune.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(n.px(Navrh.BLOK_OVLADANI)),
                    horizontalArrangement = Arrangement.spacedBy(n.px(Navrh.MEZERA_VEDLE)),
                ) {
                    Column(modifier = Modifier.width(n.px(Navrh.SLOUPEC))) {
                        val dlazdice = Modifier.fillMaxWidth().height(n.px(Navrh.DLAZDICE))
                        // SAN, kdyz ho motor umi; jinak souradnicovy tvar z modelu.
                        // Move.toString() se kvuli tomu nemeni - model o notaci vedet nema.
                        //
                        // Popisek se prepina podle stavu: za hledani je v dlazdici
                        // nejlepsi NALEZENY tah, ktery jeste nikdo nezahral; jindy je
                        // to naposledy zahrany tah, at ho zahral motor nebo ruka.
                        // Za analyzy (A1/B) je tam taky nalezeny tah z Info.
                        val hleda = state.stavHledani == StavHledani.HLEDA ||
                            state.stavHledani == StavHledani.ANALYZA
                        MetricCard(
                            if (hleda) texty.nejlepsiTah else texty.aktualniTah,
                            state.bestMoveSan ?: state.bestMove?.toString() ?: "—",
                            dlazdice,
                        )
                        Spacer(Modifier.height(n.px(Navrh.MEZERA_DLAZDIC)))
                        // Krok K1/B: po tahu z knihovny zadna hloubka neni.
                        MetricCard(
                            texty.hloubka,
                            textHloubky(state.depth, state.zKnihy, texty),
                            dlazdice,
                        )
                        Spacer(Modifier.height(n.px(Navrh.MEZERA_KARTY)))
                        // Krok U19/A: karta otevre okno Soupeř, od U7/A i v
                        // rozehrane partii (novy motor dostane pozici
                        // z historie). Za hledani ne.
                        KartaSouper(
                            engineName = state.engineName,
                            popis = popisSoupere(
                                state.motor,
                                MezeHledani(state.maxHloubka, state.maxSekund, state.elo),
                                texty,
                            ),
                            odemceno = state.stavHledani == StavHledani.KLID,
                            onOtevrit = { souperOtevren = true },
                            modifier = Modifier.fillMaxWidth().height(n.px(Navrh.KARTA)),
                        )
                    }
                    Column(modifier = Modifier.width(n.px(Navrh.SLOUPEC))) {
                        // CZ a (i) svisle na stredu dlazdice Nejlepsi tah.
                        Spacer(Modifier.height(n.px((Navrh.DLAZDICE - Navrh.SIPKY) / 2f)))
                        RadekJazyka(
                            n = n,
                            jazyk = state.jazyk,
                            onJazyk = viewModel::onJazyk,
                            onInfo = { zaznamOtevren = true },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        MezeSloupec(
                            n = n,
                            maxHloubka = state.maxHloubka,
                            maxSekund = state.maxSekund,
                            // Tytez situace jako u karty Soupeř: za hledani ani za jeho
                            // dobihani se meze menit nesmi, prislo by to az pristi tah.
                            odemceno = state.stavHledani == StavHledani.KLID,
                            onHloubkaZmena = viewModel::onHloubkaZmena,
                            onSekundyZmena = viewModel::onSekundyZmena,
                            onZadat = { zadavanaMez = it },
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = n.px(Navrh.ODSAZENI_MEZI)),
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(n.px(Navrh.SIPKY)),
                    horizontalArrangement = Arrangement.spacedBy(n.px(Navrh.MEZERA_SIPEK)),
                ) {
                    // Sipky zustavaji aktivni i na krajich historie - vypnute
                    // tlacitko by nereklo proc. Na kraji to hlasi Snackbar.
                    //
                    // Krok U6/A: stejne siroka tlacitka a Hra ve zbytku,
                    // v pomeru 160 : 160 : 160 : 174.
                    //
                    // Krok U15: (i) je nahore vedle prepinace jazyka, takze ho
                    // uz nezakryje hlaska dole.
                    val sirkaTlacitka = Modifier.weight(Navrh.VAHA_TLACITKA).fillMaxHeight()
                    StepButton(
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = texty.predchoziTahPopis,
                        onClick = viewModel::onStepBack,
                        modifier = sirkaTlacitka,
                    )
                    StepButton(
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = texty.dalsiTahPopis,
                        onClick = viewModel::onStepForward,
                        modifier = sirkaTlacitka,
                    )
                    StepButton(
                        icon = Icons.Default.Refresh,
                        contentDescription = texty.zpetKNactenePartii,
                        onClick = viewModel::onObnovPartii,
                        // Krok U6/B: zasedle bez nactene partie a tehdy, kdyz
                        // se od ni aktualni partie neodchylila. Za hledani
                        // aktivni jako sipky - ViewModel rekne, proc ne.
                        enabled = state.lzeObnovit,
                        zvyrazneny = true,
                        modifier = sirkaTlacitka,
                    )
                    HraMenu(
                        analyzaPovolena = state.sanZaznam.isNotEmpty(),
                        knihovnaZapnuta = state.knihovna,
                        hodnotaZapnuta = state.ukazovatHodnotu,
                        onOtevrit = viewModel.analyza::onMenuHra,
                        onPolozka = { polozka ->
                            provedPolozkuHry(
                                polozka,
                                viewModel,
                                nacist = { nacist.launch(arrayOf("*/*")) },
                                ulozit = { ulozit.launch(navrhJmenaSouboru()) },
                                hodiny = { hodinyOtevreny = true },
                            )
                        },
                        modifier = Modifier.weight(Navrh.VAHA_HRA).fillMaxHeight(),
                    )
                }
            }
        }

        // Barva figur v dialogu je barva strany na tahu - tahne ta, ktera
        // promenuje, a pozice se za otevreneho dialogu nemeni.
        if (state.cekaNaPromenu != null) {
            PromenaDialog(
                strana = state.position.sideToMove,
                onVyber = viewModel::onPromenaVybrana,
                onDismiss = viewModel::onPromenaZrusena,
            )
        }

        state.analyza?.okno?.let { okno ->
            OknoAnalyzyDialog(
                okno = okno,
                cislovani = Cislovani(state.prvniJeCerny, state.cisloPrvnihoTahu),
                pocetPultahu = state.sanZaznam.size,
                onSpustit = { motor, sekundy, od, `do` ->
                    if (okno.slozka == null) {
                        cekajiciSpusteni = SpusteniAnalyzy(motor, sekundy, od, `do`)
                        vyberSlozky.launch(null)
                    } else {
                        viewModel.analyza.onSpustit(motor, sekundy, od, `do`)
                    }
                },
                onPokracovat = viewModel.analyza::onPokracovat,
                onZacitZnovu = viewModel.analyza::onZacitZnovu,
                onZmenitSlozku = { vyberSlozky.launch(null) },
                onZavrit = viewModel.analyza::onZavrit,
            )
        }
        if (state.analyza?.dotazPreruseni == true) {
            PrerusitAnalyzuDialog(
                onPrerusit = viewModel.analyza::onPrerus,
                onPokracovat = viewModel.analyza::onPrerusZrusen,
            )
        }

        state.potvrzeniNovePartie?.let { pultahu ->
            AlertDialog(
                onDismissRequest = viewModel::onNovaPartieZrusena,
                title = { Text(texty.zahajitNovouPartii) },
                text = { Text(texty.potvrzeniNovePartie(pultahu)) },
                confirmButton = {
                    TextButton(onClick = viewModel::onNovaPartiePotvrzena) { Text(texty.novaPartie) }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::onNovaPartieZrusena) { Text(texty.zrusit) }
                },
            )
        }

        // Krok U19/A: pred dialogem zadani, aby dialog Elo byl nad oknem.
        // Za hledani a analyzy se okno neotevre (KartaSouper), stejne jako
        // driv vyber motoru; ViewModel to hlida taky.
        // Krok U19/B: volba se provede a okno se zavre, i kdyz ji ViewModel
        // odmitne (hlaska pak sviti na hlavni obrazovce). Zrušit nic nevraci -
        // dokud je okno otevrene, nic se nemeni.
        if (hodinyOtevreny) {
            HodinyOkno(
                nastaveni = state.nastaveniHodin,
                onPouzit = {
                    viewModel.onNastaveniHodin(it)
                    hodinyOtevreny = false
                },
                onZrusit = { hodinyOtevreny = false },
            )
        }

        if (souperOtevren) {
            val zavriOkno = { souperOtevren = false }
            SouperOkno(
                motor = state.motor,
                meze = MezeHledani(state.maxHloubka, state.maxSekund, state.elo),
                eloOslabeniStockfishe = state.eloOslabeniStockfishe,
                onVyberMotoru = { viewModel.onVyberMotoru(it); zavriOkno() },
                onPlnaSila = { viewModel.onPlnaSila(true); zavriOkno() },
                onZadatElo = { zadaniEloSouper = it },
                onPredvolba = { viewModel.onPredvolba(it); zavriOkno() },
                onZrusit = zavriOkno,
            )
        }

        // Krok U19/B: rozsah vzdy Stockfishe, ne state.rozsahElo - ten patri
        // vybranemu motoru a u jineho je null. Zadani se po potvrzeni zavre
        // vzdy, okno Soupeř jen tehdy, kdyz se Elo nastavilo. Zruseni zadani
        // nic nemeni a okno zustane.
        zadaniEloSouper?.let { predvyplneno ->
            val sf = EngineId.STOCKFISH
            ZadaniMezeDialog(
                nadpis = texty.silaElo,
                rozsah = "" + sf.minElo + "–" + sf.maxElo,
                hodnota = predvyplneno,
                onPotvrdit = {
                    val nastaveno = viewModel.onEloStockfishe(it)
                    zadaniEloSouper = null
                    if (nastaveno) souperOtevren = false
                },
                onDismiss = { zadaniEloSouper = null },
            )
        }

        zadavanaMez?.let { mez ->
            val zavri = { zadavanaMez = null }
            when (mez) {
                ZadavanaMez.HLOUBKA -> ZadaniMezeDialog(
                    nadpis = texty.maxHloubka,
                    rozsah = "" + state.rozsahHloubky.first + "–" + state.rozsahHloubky.last,
                    hodnota = state.maxHloubka,
                    onPotvrdit = { viewModel.onHloubkaZadana(it); zavri() },
                    onDismiss = zavri,
                )
                ZadavanaMez.SEKUNDY -> ZadaniMezeDialog(
                    nadpis = texty.maxSekund,
                    rozsah = texty.rozsahSekund(EngineId.MIN_SEKUND, EngineId.MAX_SEKUND),
                    hodnota = state.maxSekund,
                    onPotvrdit = { viewModel.onSekundyZadane(it); zavri() },
                    onDismiss = zavri,
                )
            }
        }

        if (zaznamOtevren) {
            // Cislovani i zaznam jsou obe ve stavu, takze se popup prekresli
            // zaroven - at uz tah pribyl za jeho otevreni, nebo se nactela
            // cela partie z PGN, ktera zacina cernym a jinym cislem tahu.
            ZaznamDialog(
                radky = zapisPartie(
                    state.sanZaznam,
                    state.prvniJeCerny,
                    state.cisloPrvnihoTahu,
                ),
                aktivniIndex = state.historyIndex,
                zahajeni = state.zahajeni,
                hloubka = textHloubky(state.depth, state.zKnihy, texty),
                varianta = state.varianta,
                predchoziVolba = state.predchoziVolba,
                skore = state.skoreCp,
                ukazovatHodnotu = state.ukazovatHodnotu,
                onSkok = { index ->
                    viewModel.skocNaTah(index)
                    // Smyslem klepnuti je podivat se na desku, kterou dialog
                    // prekryva - takze se zaroven zavre.
                    zaznamOtevren = false
                },
                onDismiss = { zaznamOtevren = false },
            )
        }
    }
}
