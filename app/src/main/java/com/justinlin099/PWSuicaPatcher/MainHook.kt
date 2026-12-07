package com.justinlin099.PWSuicaPatcher

import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

class MainHook : IXposedHookLoadPackage {

    private val customIccid = "8981012345678901230"
    private val customMccMnc = "44010"
    private val customOperatorName = "NTT DOCOMO"

    // Keep the allowlist explicit; avoid matching unrelated packages by substring.
    private val targetPackages = setOf(
        "android",
        "com.android.phone",
        "com.google.android.gms",
        "com.google.android.gsf"
    )

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName !in targetPackages) return

        XposedBridge.log(
            "PW_SUICA_PATCHER: processing package=${lpparam.packageName}, process=${lpparam.processName}"
        )
        hookTelephonyInfo(lpparam)
    }

    private fun hookTelephonyInfo(lpparam: XC_LoadPackage.LoadPackageParam) {
        val classLoader = lpparam.classLoader

        val telephonyManagerClass = findClassSafely(
            "android.telephony.TelephonyManager", classLoader, lpparam.packageName
        )
        if (telephonyManagerClass != null) {
            hookAllSafely(telephonyManagerClass, "getSimOperator", lpparam.packageName,
                XC_MethodReplacement.returnConstant(customMccMnc))
            hookAllSafely(telephonyManagerClass, "getNetworkOperator", lpparam.packageName,
                XC_MethodReplacement.returnConstant(customMccMnc))
            hookAllSafely(telephonyManagerClass, "getSimOperatorName", lpparam.packageName,
                XC_MethodReplacement.returnConstant(customOperatorName))
            hookAllSafely(telephonyManagerClass, "getSimSerialNumber", lpparam.packageName,
                XC_MethodReplacement.returnConstant(customIccid))
            hookAllSafely(telephonyManagerClass, "getIccId", lpparam.packageName,
                XC_MethodReplacement.returnConstant(customIccid))
        }

        val subscriptionInfoClass = findClassSafely(
            "android.telephony.SubscriptionInfo", classLoader, lpparam.packageName
        )
        if (subscriptionInfoClass != null) {
            hookSafely("SubscriptionInfo.getMccString", lpparam.packageName) {
                XposedHelpers.findAndHookMethod(
                    subscriptionInfoClass, "getMccString",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            param.result = customMccMnc.substring(0, 3)
                        }
                    }
                )
            }
            hookSafely("SubscriptionInfo.getMncString", lpparam.packageName) {
                XposedHelpers.findAndHookMethod(
                    subscriptionInfoClass, "getMncString",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            param.result = customMccMnc.substring(3)
                        }
                    }
                )
            }
            hookAllSafely(subscriptionInfoClass, "getIccId", lpparam.packageName,
                XC_MethodReplacement.returnConstant(customIccid))
        }

        val uiccCardInfoClass = findClassSafely(
            "android.telephony.UiccCardInfo", classLoader, lpparam.packageName
        )
        if (uiccCardInfoClass != null) {
            hookAllSafely(uiccCardInfoClass, "getIccId", lpparam.packageName,
                XC_MethodReplacement.returnConstant(customIccid))
        }
    }

    private fun findClassSafely(
        className: String,
        classLoader: ClassLoader,
        packageName: String
    ): Class<*>? = try {
        XposedHelpers.findClass(className, classLoader)
    } catch (t: Throwable) {
        XposedBridge.log(
            "PW_SUICA_PATCHER: class unavailable: $className in $packageName (${t.javaClass.simpleName})"
        )
        null
    }

    private fun hookAllSafely(
        clazz: Class<*>,
        methodName: String,
        packageName: String,
        callback: XC_MethodHook
    ) {
        try {
            val hooked = XposedBridge.hookAllMethods(clazz, methodName, callback)
            if (hooked.isEmpty()) {
                XposedBridge.log(
                    "PW_SUICA_PATCHER: no matching method: ${clazz.name}.$methodName in $packageName"
                )
            } else {
                XposedBridge.log(
                    "PW_SUICA_PATCHER: hook installed: ${clazz.name}.$methodName " +
                        "(${hooked.size} overload(s)) in $packageName"
                )
            }
        } catch (t: Throwable) {
            XposedBridge.log(
                "PW_SUICA_PATCHER: hook unavailable: ${clazz.name}.$methodName in $packageName " +
                    "(${t.javaClass.simpleName})"
            )
        }
    }

    private inline fun hookSafely(
        apiName: String,
        packageName: String,
        action: () -> Unit
    ) {
        try {
            action()
            XposedBridge.log("PW_SUICA_PATCHER: hook installed: $apiName in $packageName")
        } catch (t: Throwable) {
            XposedBridge.log(
                "PW_SUICA_PATCHER: hook unavailable: $apiName in $packageName (${t.javaClass.simpleName})"
            )
        }
    }
}