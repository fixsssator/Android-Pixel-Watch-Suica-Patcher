package com.justinlin099.PWSuicaPatcher

import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * Minimal GMS-only carrier spoof for Suica provisioning.
 *
 * Deliberately avoids system_server, Phone, GSF, ICCID/serial-number APIs,
 * and GMS isolated/unstable processes to reduce collateral effects on
 * Play Integrity and unrelated Google services.
 */
class MainHook : IXposedHookLoadPackage {

    private val customMcc = "440"
    private val customMnc = "10"
    private val customMccMnc = customMcc + customMnc
    private val customOperatorName = "NTT DOCOMO"
    private val customCountryIso = "jp"

    private val gmsPackage = "com.google.android.gms"
    private val gmsMainProcess = "com.google.android.gms"

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != gmsPackage) return

        // Do not inject into .unstable, :snet, .persistent, or other GMS
        // processes. In particular, leave isolated integrity/attestation
        // processes untouched.
        if (lpparam.processName != gmsMainProcess) {
            XposedBridge.log(
                "PW_SUICA_PATCHER: skipped GMS process=${lpparam.processName}"
            )
            return
        }

        XposedBridge.log(
            "PW_SUICA_PATCHER: applying minimal carrier hooks in ${lpparam.processName}"
        )
        hookTelephonyInfo(lpparam)
    }

    private fun hookTelephonyInfo(lpparam: XC_LoadPackage.LoadPackageParam) {
        val classLoader = lpparam.classLoader

        val telephonyManagerClass = findClassSafely(
            "android.telephony.TelephonyManager", classLoader
        )
        if (telephonyManagerClass != null) {
            hookAllSafely(telephonyManagerClass, "getSimOperator",
                XC_MethodReplacement.returnConstant(customMccMnc))
            hookAllSafely(telephonyManagerClass, "getNetworkOperator",
                XC_MethodReplacement.returnConstant(customMccMnc))
            hookAllSafely(telephonyManagerClass, "getSimOperatorName",
                XC_MethodReplacement.returnConstant(customOperatorName))
            hookAllSafely(telephonyManagerClass, "getSimCountryIso",
                XC_MethodReplacement.returnConstant(customCountryIso))
            hookAllSafely(telephonyManagerClass, "getNetworkCountryIso",
                XC_MethodReplacement.returnConstant(customCountryIso))
        }

        val subscriptionInfoClass = findClassSafely(
            "android.telephony.SubscriptionInfo", classLoader
        )
        if (subscriptionInfoClass != null) {
            hookAllSafely(subscriptionInfoClass, "getMccString",
                XC_MethodReplacement.returnConstant(customMcc))
            hookAllSafely(subscriptionInfoClass, "getMncString",
                XC_MethodReplacement.returnConstant(customMnc))
            hookAllSafely(subscriptionInfoClass, "getCountryIso",
                XC_MethodReplacement.returnConstant(customCountryIso))
        }
    }

    private fun findClassSafely(
        className: String,
        classLoader: ClassLoader
    ): Class<*>? = try {
        XposedHelpers.findClass(className, classLoader)
    } catch (t: Throwable) {
        XposedBridge.log(
            "PW_SUICA_PATCHER: class unavailable: $className (${t.javaClass.simpleName})"
        )
        null
    }

    private fun hookAllSafely(
        clazz: Class<*>,
        methodName: String,
        callback: XC_MethodHook
    ) {
        try {
            val hooked = XposedBridge.hookAllMethods(clazz, methodName, callback)
            if (hooked.isEmpty()) {
                XposedBridge.log(
                    "PW_SUICA_PATCHER: no matching method: ${clazz.name}.$methodName"
                )
            } else {
                XposedBridge.log(
                    "PW_SUICA_PATCHER: hooked ${clazz.name}.$methodName " +
                        "(${hooked.size} overload(s))"
                )
            }
        } catch (t: Throwable) {
            XposedBridge.log(
                "PW_SUICA_PATCHER: hook unavailable: ${clazz.name}.$methodName " +
                    "(${t.javaClass.simpleName})"
            )
        }
    }
}
