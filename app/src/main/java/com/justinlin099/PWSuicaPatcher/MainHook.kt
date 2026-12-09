package com.justinlin099.PWSuicaPatcher

import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

class MainHook : IXposedHookLoadPackage {

    // Профиль подмены: "US" или "JP". Меняется одной строкой.
    private val PROFILE = "US"

    private class Profile(
        val mccMnc: String,
        val country: String,
        val operatorName: String,
        val iccid: String
    )

    private val profile: Profile = when (PROFILE) {
        "JP" -> Profile("44010", "jp", "NTT DOCOMO", "8981012345678901230")
        else -> Profile("310260", "us", "T-Mobile", "89012604123456789012")
    }

    // gms и system_server НЕ трогаем: иначе Play Integrity падает до BASIC.
    private val targetPackages = setOf(
        "com.android.phone",
        "com.google.android.gsf",
        "com.google.android.apps.walletnfcrel",
        "com.google.android.apps.wearables.maestro.companion"
    )

    private val logged = HashSet<String>()

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        val pkg = lpparam.packageName
        if (!targetPackages.contains(pkg)) return

        val proc = lpparam.processName ?: pkg
        if (isIntegrityProcess(proc)) {
            XposedBridge.log("PW_SUICA_PATCHER: Skipping integrity process: $proc")
            return
        }

        XposedBridge.log("PW_SUICA_PATCHER: profile=$PROFILE applying to $pkg (process: $proc)")
        hookTelephonyInfo(lpparam, proc)
    }

    private fun isIntegrityProcess(proc: String): Boolean {
        val p = proc.lowercase()
        return p.endsWith(".unstable") ||
            p.contains("snet") ||
            p.contains("droidguard") ||
            p.contains("integrity")
    }

    private fun hookConst(cls: Class<*>, method: String, value: Any, proc: String) {
        XposedBridge.hookAllMethods(cls, method, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                param.result = value
                val key = "${cls.simpleName}.$method@$proc"
                val first = synchronized(logged) { logged.add(key) }
                if (first) {
                    XposedBridge.log("PW_SUICA_PATCHER: $key -> $value")
                }
            }
        })
    }

    private fun hookTelephonyInfo(lpparam: XC_LoadPackage.LoadPackageParam, proc: String) {
        val classLoader = lpparam.classLoader
        val p = profile

        try {
            val tm = XposedHelpers.findClass("android.telephony.TelephonyManager", classLoader)
            hookConst(tm, "getSimOperator", p.mccMnc, proc)
            hookConst(tm, "getNetworkOperator", p.mccMnc, proc)
            hookConst(tm, "getSimOperatorName", p.operatorName, proc)
            hookConst(tm, "getNetworkOperatorName", p.operatorName, proc)
            hookConst(tm, "getSimCountryIso", p.country, proc)
            hookConst(tm, "getNetworkCountryIso", p.country, proc)
            hookConst(tm, "getSimSerialNumber", p.iccid, proc)
            hookConst(tm, "getIccId", p.iccid, proc)
        } catch (e: Throwable) {
            XposedBridge.log("PW_SUICA_PATCHER: Failed to hook TelephonyManager in $proc: $e")
        }

        try {
            val si = XposedHelpers.findClass("android.telephony.SubscriptionInfo", classLoader)
            hookConst(si, "getMccString", p.mccMnc.substring(0, 3), proc)
            hookConst(si, "getMncString", p.mccMnc.substring(3), proc)
            hookConst(si, "getCountryIso", p.country, proc)
            hookConst(si, "getIccId", p.iccid, proc)
        } catch (e: Throwable) {
            XposedBridge.log("PW_SUICA_PATCHER: Failed to hook SubscriptionInfo in $proc: $e")
        }

        try {
            val uicc = XposedHelpers.findClass("android.telephony.UiccCardInfo", classLoader)
            hookConst(uicc, "getIccId", p.iccid, proc)
        } catch (e: Throwable) {
            XposedBridge.log("PW_SUICA_PATCHER: Could not hook UiccCardInfo in $proc: $e")
        }
    }
}
