package com.example.ui.onboarding

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Shield
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.data.SanadPath

data class StartupPermissionDecision(
    val path: SanadPath,
    val notificationsRefused: Boolean,
    val vpnRefused: Boolean,
    val waqfaRefused: Boolean,
    val waqfaConsentAccepted: Boolean,
)

internal enum class OnboardingStage(val stepIndex: Int) {
    INTRO_1(0),
    INTRO_2(1),
    INTRO_3(2),
    PERM_NOTIFICATIONS(3),
    PERM_VPN(4),
    PERM_WAQFA(5),
    ;

    fun previous(): OnboardingStage? = when (this) {
        INTRO_1 -> null
        INTRO_2 -> INTRO_1
        INTRO_3 -> INTRO_2
        PERM_NOTIFICATIONS -> INTRO_3
        PERM_VPN -> PERM_NOTIFICATIONS
        PERM_WAQFA -> PERM_VPN
    }
}

internal data class OnboardingIntroCardSpec(
    val stage: OnboardingStage,
    val cardNumber: Int,
    val badge: String,
    val title: String,
    val subtitle: String,
    val highlights: List<String>,
    val icon: ImageVector,
    val nextLabel: String,
)

internal val SANAD_INTRO_CARDS = listOf(
    OnboardingIntroCardSpec(
        stage = OnboardingStage.INTRO_1,
        cardNumber = 1,
        badge = "١ من ٣ • حماية هادئة",
        title = "أهلاً بك في «سَنَد»",
        subtitle = "رفيقك الرقمي لحماية هادئة بدون قطع الإنترنت أو مراقبة تصفحك.",
        highlights = listOf(
            "تصفية ذكية عبر DNS العائلي (1.1.1.3 / 1.0.0.3) مع دعم IPv6",
            "خصوصية كاملة: لا يحفظ سجل المواقع ولا الرسائل ولا الموقع الجغرافي",
            "يعمل بخفة في الخلفية دون التأثير على اتصالك اليومي",
        ),
        icon = Icons.Filled.Shield,
        nextLabel = "التالي",
    ),
    OnboardingIntroCardSpec(
        stage = OnboardingStage.INTRO_2,
        cardNumber = 2,
        badge = "٢ من ٣ • دعم وقت الرغبة",
        title = "لحظة «وقفة» ومساحة التهدئة",
        subtitle = "أدوات مساندة تساعدك على تجاوز لحظات الضعف والضغط بهدوء.",
        highlights = listOf(
            "كيبورد «وقفة» يفحص كلمات البحث محلياً في الذاكرة فقط دون حفظ أي نص",
            "يتجاوز حقول كلمات المرور والبحث الطبي والتعليمي تلقائياً",
            "زر «محتاج مساعدة» يوفر تمرين تنفس ومؤقت تهدئة ١٥ دقيقة",
        ),
        icon = Icons.Filled.Keyboard,
        nextLabel = "التالي",
    ),
    OnboardingIntroCardSpec(
        stage = OnboardingStage.INTRO_3,
        cardNumber = 3,
        badge = "٣ من ٣ • مسار واحد متكامل",
        title = "تعافي شخصي وإدارة عن بُعد معاً",
        subtitle = "كل الأدوات في تجربة واحدة متكاملة دون تعقيد أو تقسيم للمسارات.",
        highlights = listOf(
            "تشغيل التصفية والتهدئة الفردية على جهازك مع إحصائيات الأسبوع الماضي",
            "ربط جهازك بصديق رحلة موثوق للمساندة والالتزام بموافقتك الصريحة",
            "إدارة ومتابعة أجهزة أخرى عن بُعد كـ «مدير» من تبويب المتابعة في أي وقت",
        ),
        icon = Icons.Filled.Devices,
        nextLabel = "ابدأ تفعيل الأذونات",
    ),
)
