package com.justinlin099.PWSuicaPatcher

import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

class MainHook : IXposedHookLoadPackage {

    private val CUSTOM_ICCID = "8981012345678901230"
    private val CUSTOM_MCC_MNC = "44010"
    private val CUSTOM_OPERATOR_NAME = "NTT DOCOMO"

    // system_server ("android") не нужен для Suica: приложения получают SIM-данные
    // через binder из com.android.phone, а хуки в system_server ломают атрибуцию/Strong Integrity.
    private val HOOK_SYSTEM_SERVER = false

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        val pkg = lpparam.packageName
        val proc = lpparam.processName ?: pkg

        val targetPackages = listOf(
            "com.android.phone",
            "com.google.android.gms",
            "com.google.android.gsf"
        )

        val isTarget = targetPackages.contains(pkg) ||
            (HOOK_SYSTEM_SERVER && pkg == "android")
        if (!isTarget) return

        // Не трогаем процессы, где работают DroidGuard / SafetyNet / Play Integrity.
        // Любой хук в gms.unstable = BASIC вместо STRONG.
        if (isIntegrityProcess(proc)) {
            XposedBridge.log("PW_SUICA_PATCHER: Skipping integrity process: $proc")
            return
        }

        XposedBridge.log("PW_SUICA_PATCHER: Applying SIM Spoofer to $pkg (process: $proc)")
        hookTelephonyInfo(lpparam)
    }

    private fun isIntegrityProcess(proc: String): Boolean {
        val p = proc.lowercase()
        return p.endsWith(".unstable") ||
            p.contains("snet") ||
            p.contains("droidguard") ||
            p.contains("integrity")
    }

    private fun hookTelephonyInfo(lpparam: XC_LoadPackage.LoadPackageParam) {
        val classLoader = lpparam.classLoader

        // Hook TelephonyManager
        try {
            val telephonyManagerClass = XposedHelpers.findClass("android.telephony.TelephonyManager", classLoader)
            XposedBridge.hookAllMethods(telephonyManagerClass, "getSimOperator", XC_MethodReplacement.returnConstant(CUSTOM_MCC_MNC))
            XposedBridge.hookAllMethods(telephonyManagerClass, "getNetworkOperator", XC_MethodReplacement.returnConstant(CUSTOM_MCC_MNC))
            XposedBridge.hookAllMethods(telephonyManagerClass, "getSimOperatorName", XC_MethodReplacement.returnConstant(CUSTOM_OPERATOR_NAME))
            XposedBridge.hookAllMethods(telephonyManagerClass, "getSimSerialNumber", XC_MethodReplacement.returnConstant(CUSTOM_ICCID))
            XposedBridge.hookAllMethods(telephonyManagerClass, "getIccId", XC_MethodReplacement.returnConstant(CUSTOM_ICCID))
        } catch (e: Throwable) {
            XposedBridge.log("PW_SUICA_PATCHER: Failed to hook TelephonyManager in ${lpparam.packageName}: $e")
        }

        // Hook SubscriptionInfo
        try {
            val subscriptionInfoClass = XposedHelpers.findClass("android.telephony.SubscriptionInfo", classLoader)
            XposedHelpers.findAndHookMethod(subscriptionInfoClass, "getMccString", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    param.result = CUSTOM_MCC_MNC.substring(0, 3)
                }
            })
            XposedHelpers.findAndHookMethod(subscriptionInfoClass, "getMncString", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    param.result = CUSTOM_MCC_MNC.substring(3)
                }
            })
            XposedBridge.hookAllMethods(subscriptionInfoClass, "getIccId", XC_MethodReplacement.returnConstant(CUSTOM_ICCID))
        } catch (e: Throwable) {
            XposedBridge.log("PW_SUICA_PATCHER: Failed to hook SubscriptionInfo in ${lpparam.packageName}: $e")
        }
        
        // Hook UiccCardInfo
        try {
            val uiccCardInfoClass = XposedHelpers.findClass("android.telephony.UiccCardInfo", classLoader)
            XposedBridge.hookAllMethods(uiccCardInfoClass, "getIccId", XC_MethodReplacement.returnConstant(CUSTOM_ICCID))
        } catch (e: Throwable) {
            XposedBridge.log("PW_SUICA_PATCHER: Could not hook UiccCardInfo in ${lpparam.packageName}: $e")
        }
    }
}
