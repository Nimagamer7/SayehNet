package com.example.vpn

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.example.data.model.AppSettings

data class SmartRouteAppItem(
    val packageName: String,
    val label: String,
    val isAutoDetectedIran: Boolean,
    val categoryLabel: String? = null
)

/**
 * Detects installed Iranian apps for per-app VPN bypass (Smart Route) using
 * minimal launcher intent visibility (<queries> MAIN/LAUNCHER in AndroidManifest.xml).
 */
object SmartRouteDetector {

    // Known non-Iranian or VPN-bypassed packages that must never be auto-bypassed.
    private val excludedPrefixes = listOf(
        "org.telegram",
        "com.instagram",
        "com.whatsapp",
        "com.google",
        "com.android",
        "com.facebook",
        "com.twitter",
        "com.x.",
        "com.tiktok",
        "com.zhiliaoapp.musically",
        "com.netflix",
        "com.spotify",
        "com.openai",
        "com.discord",
        "com.reddit",
        "com.snapchat",
        "com.microsoft",
        "com.meta",
        "com.youtube",
        "com.viber",
        "com.pinterest",
        "com.linkedin",
        "com.github",
        "com.twitch",
        "com.amazon",
        "com.apple",
        "com.valve",
        "com.supercell",
        "com.epicgames",
        "com.activision",
        "com.ea.",
        "com.radiojavan",
        "radiojavan",
        "org.mozilla",
        "com.brave",
        "com.opera"
    )

    private val excludedKeywords = listOf(
        "radiojavan",
        "telegram",
        "instagram",
        "whatsapp",
        "v2ray",
        "xray",
        "shadowsocks",
        "singbox",
        "clash",
        "hiddify",
        "streisand",
        "nekobox",
        "nekoray"
    )

    private val bankAndPayPackages = setOf(
        // Neobanks & Digital Banks (verified official IDs)
        "com.samanpr.blu", "com.samanpr.blujr",
        "com.dotin.wepod", "com.dotin.zepod",
        "digital.neobank", "com.aban.bank", "ir.karafarinbank.hibank",
        "com.pasargad.wepod", "ir.pasargad.wepod", "com.pasargad.bankino", "ir.pasargad.bankino",
        "com.saman.blubank", "com.sdb.blubank", "ir.blubank.app",
        // Major Mobile Banks
        "ir.bmi.bam.nativeweb", "com.bmi.baam", "ir.bmi.baam", "ir.bmi.android",
        "com.pmb.mobile", "com.bpm.mobile", "com.tosan.mbbank.mellat", "com.isc.bankmellat", "com.mellat.hamrah",
        "ir.tejaratbank.tata.mobile.android.tejarat", "com.isc.tejarat", "ir.tejarat.hamrah",
        "com.isc.bsinew", "com.isc.saderat", "ir.saderat.hamrah",
        "com.tosan.dara.sepah", "com.isc.sepah",
        "com.maskanmobilebank", "com.isc.maskan",
        "com.refahbank.dpi.android", "com.isc.refah",
        "com.bki.mobile", "com.isc.keshavarzi",
        "com.sb.mobile", "com.saman.mobilebank", "ir.saman.mobilebank",
        "com.parsmobapp", "com.parsian.mobilebank", "ir.parsian.mb",
        "mob.banking.android.pasargad", "mob.banking.android.resalat",
        "com.ada.mbank.mehr", "ir.mehrbank",
        "com.farazpardazan.enbank", "ir.enbank.hamrah",
        "com.shahr-it.shahrplus", "ir.shahrbank.app",
        "ir.bankday.dayjet", "ir.bankday.app",
        "com.gardeshgaribank.mbanking", "ir.gardeshgari.mobile",
        "com.ayandeh.kilid", "com.kilid.abnabat",
        "ir.qmb.app", "ir.resalat.mobilebank", "ir.shaparak",
        "ir.karafarin.mobilebank", "ir.sinabank.app", "ir.postbank.app", "ir.bankmellat.hamrah",
        // Payments, Cards, BNPL & Insurance
        "com.sibche.aspardproject.app", "ir.sep.asanpardakht", "com.asanpardakht.ap", "com.sib.sep",
        "com.mci.hamrahcard", "ir.top.app", "ir.pec.top", "com.pec.top",
        "ir.shaparak.eva", "ir.sadad.iva", "com.sadad.iva",
        "com.bpm.sekeh", "ir.sekeh",
        "ir.digipay.app", "com.digipay.app", "ir.digipay",
        "com.snap_pay", "com.snapp.pay", "ir.snapppay",
        "com.tara.app", "ir.tara",
        "com.azki.app", "ir.azki", "com.bimebazar.app", "ir.bimebazar",
        // Brokerage, Crypto & Gold
        "com.emofid.rnmofid", "com.mofid.easytrader", "ir.mofid.easytrader", "com.agah.app", "ir.agah",
        "market.nobitex", "io.nobitex.android", "com.nobitex.app", "ir.nobitex.app",
        "ir.wallex.app", "com.wallex.app",
        "com.ramzinex.app", "ir.ramzinex.app",
        "ir.tabdeal.app", "com.tabdeal.app",
        "io.bitpin.app", "com.bitpin.app",
        "ir.ompfinex", "ir.tetherland", "ir.abantether",
        "gold.milli.app"
    )

    private val taxiAndMapPackages = setOf(
        "cab.snapp.passenger", "cab.snapp.driver", "com.snapp.passenger",
        "com.snapp.box", "com.snapp.food", "com.snapp.doctor", "com.snapp.trip", "com.snapp.express",
        "com.snappmarket.app", "com.zoodfood.android",
        "taxi.tap30.passenger", "taxi.tap30.driver", "tax.tap30.passenger", "com.tapsi.passenger",
        "com.alopeyk.app", "org.rajman.neshan.traffic.tehran.navigator", "ir.neshan.traffic",
        "app.balad", "ir.balad", "ir.miare", "ir.maxim", "ir.carpino",
        "ir.alibaba.app", "com.alibaba.ir", "ir.mrbilit", "com.snapptrip.app",
        "ir.jabama.android", "ir.jajiga.app", "ir.otaghak", "ir.flightio"
    )

    private val shoppingPackages = setOf(
        "com.digikala", "com.digikala.firebolt", "com.digikala.jet", "com.digikala.seller",
        "ir.divar", "com.divar",
        "ir.sheypoor.mobile", "com.sheypoor.mobile",
        "ir.torob", "com.torob",
        "ir.basalam.market", "com.basalam.app", "ir.basalam",
        "ir.okala.app", "ir.snappfood", "ir.snappmarket", "ir.snappexpress",
        "ir.banimode", "com.banimode", "com.technolife", "ir.technolife",
        "ir.mobit", "com.khanoumi", "ir.modiseh", "ir.timcheh",
        "ir.achareh", "ir.ostadkar", "ir.delino", "ir.behtarino"
    )

    private val messengerPackages = setOf(
        "ir.eitaa.messenger", "org.eitaa.messenger",
        "ir.nasim", "ir.soroush.messenger", "ir.igap.messenger",
        "ir.rubika", "ir.rubika.a", "app.rbmain.a", "app.rbk.jalase",
        "ir.medu.shad", "ir.shad.app", "ai.bale.messenger"
    )

    private val mediaPackages = setOf(
        "com.aparat", "com.aparat.sport", "ir.aparat", "ir.aparatkids", "com.sabaidea.aparat",
        "com.filimo", "ir.filimo", "com.sabaidea.filimo",
        "com.namava", "com.shatelland.namava",
        "ir.telewebion", "com.telewebion",
        "com.filmnet.app", "ir.filmnet", "ir.gapfilm", "ir.tamasha", "ir.lenz",
        "com.varzesh3.app", "ir.varzesh3", "com.anten.app", "ir.anten",
        "com.football360", "ir.football360",
        "com.taaghche.app", "ir.taaghche", "com.fidibo.app", "ir.fidibo",
        "com.navaar.app", "ir.shenoto"
    )

    private val storeAndTelecomPackages = setOf(
        "com.farsitel.bazaar", "ir.mservices.market", "com.myket.app", "ir.myket.app", "ir.sibche",
        "com.mci.myhamrah", "ir.mci.ecareapp",
        "com.irancell.myirancell", "ir.irancell.myirancell",
        "com.rightel.myrightel", "ir.rightel.myrightel",
        "ir.shatel.myshatel", "ir.asiatech.myasiatech", "ir.tci.mytci",
        "ir.police.my", "ir.gov.my", "ir.post.tracking",
        "ir.tamin.my", "ir.salamat.my", "ir.sana.adliran", "ir.sakha", "ir.dolat.man"
    )

    private val bankKeywords = listOf(
        "bank", "shaparak", "pardakht", "sadad", "blubank", "wepod", "bankino",
        "baam", "digipay", "snapppay", "tejarat", "mellat", "saderat", "sepah",
        "melli", "parsian", "pasargad", "keshavarzi", "maskan", "refah", "resalat",
        "ayandeh", "sina", "shahr", "karafarin", "enbank", "postbank", "mehr",
        "sejam", "mofid", "agah", "farabi", "nobitex", "wallex", "ramzinex", "tabdeal", "bitpin"
    )

    fun isKnownIranianApp(packageName: String): Boolean = detectCategory(packageName) != null

    fun detectCategory(packageName: String): String? {
        val pkg = packageName.trim().lowercase()
        if (pkg.isEmpty()) return null

        if (excludedPrefixes.any { pkg.startsWith(it) }) return null
        if (excludedKeywords.any { pkg.contains(it) }) return null

        return when {
            pkg in bankAndPayPackages -> "بانک و پرداخت"
            pkg in taxiAndMapPackages -> "تاکسی و نقشه"
            pkg in shoppingPackages -> "خرید و خدمات"
            pkg in messengerPackages -> "پیام‌رسان"
            pkg in mediaPackages -> "فیلم و رسانه"
            pkg in storeAndTelecomPackages -> "اپراتور و استور"
            pkg.startsWith("com.samanpr.") || pkg.startsWith("com.dotin.") ||
                pkg.startsWith("com.tosan.") || pkg.startsWith("mob.banking.android.") ||
                pkg.startsWith("com.farazpardazan.") -> "بانک و پرداخت"
            pkg.startsWith("cab.snapp.") || pkg.startsWith("taxi.tap30.") ||
                pkg.startsWith("tax.tap30.") -> "تاکسی و نقشه"
            pkg.startsWith("ir.mci.") || pkg.startsWith("ir.irancell.") || pkg.startsWith("ir.rightel.") ||
                pkg.startsWith("ir.gov.") || pkg.startsWith("ir.police.") -> "اپراتور و دولت"
            pkg.startsWith("ir.") -> {
                if (bankKeywords.any { pkg.contains(it) }) "بانک و پرداخت"
                else "برنامه ایرانی"
            }
            pkg.contains(".ir.") -> "برنامه ایرانی"
            else -> null
        }
    }

    fun loadLaunchableApps(context: Context): List<SmartRouteAppItem> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        }.getOrDefault(emptyList())

        val seen = HashSet<String>()
        val items = mutableListOf<SmartRouteAppItem>()
        for (ri in resolveInfos) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == context.packageName || !seen.add(pkg)) continue
            val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg).ifBlank { pkg }
            val category = detectCategory(pkg)
            items.add(
                SmartRouteAppItem(
                    packageName = pkg,
                    label = label,
                    isAutoDetectedIran = category != null,
                    categoryLabel = category
                )
            )
        }
        return items.sortedWith(
            compareByDescending<SmartRouteAppItem> { it.isAutoDetectedIran }
                .thenBy { it.label.lowercase() }
        )
    }

    fun getBypassedPackageNames(context: Context, settings: AppSettings): Set<String> {
        if (!settings.smartRouteEnabled) return emptySet()
        return loadLaunchableApps(context)
            .asSequence()
            .filter { it.isAutoDetectedIran && it.packageName != context.packageName }
            .map { it.packageName }
            .toCollection(linkedSetOf())
    }
}
