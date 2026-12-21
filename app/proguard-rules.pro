# Optional mediation adapters bundled as references by Adivery.
# These networks are not required for Adivery's core ad formats unless enabled
# in the publisher dashboard. Keep R8 from treating absent optional adapters
# as fatal; this mirrors Adivery's official Android sample ProGuard guidance.

-dontwarn com.adivery.data.**
-dontwarn com.chartboost.sdk.**
-dontwarn com.adcolony.sdk.**
-dontwarn com.google.ads.interactivemedia.v3.api.**
-dontwarn com.google.android.gms.ads.**
-dontwarn com.google.common.**
-dontwarn com.unity3d.**
-dontwarn com.ironsource.mediationsdk.**
-dontwarn com.mbridge.msdk.**
-dontwarn com.startapp.sdk.**
-dontwarn com.google.android.gms.internal.ads.**
