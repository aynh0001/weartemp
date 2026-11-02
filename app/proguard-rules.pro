# Samsung Health Sensor SDK 1.4.1
# 该 aar 以 files() 引入，consumer 规则不会自动生效，故在此显式声明（与 aar 内 proguard.txt 一致）

-keepparameternames
-keepattributes Exceptions,InnerClasses,Signature,Deprecated,SourceFile,LineNumberTable,*Annotation*,EnclosingMethod

-keep public class com.samsung.android.service.health.tracking.data.DataPoint { public *; }
-keep public class com.samsung.android.service.health.tracking.data.HealthTrackerType { public *; }
-keep public class com.samsung.android.service.health.tracking.data.TrackerUserProfile { public *; }
-keep public class com.samsung.android.service.health.tracking.data.TrackerUserProfile$* { public *; }
-keep public class com.samsung.android.service.health.tracking.data.Value { public *; }
-keep public class com.samsung.android.service.health.tracking.data.ValueKey { public *; }
-keep public class com.samsung.android.service.health.tracking.data.ValueKey$* { public *; }
-keepnames public class com.samsung.android.service.health.tracking.data.ServiceValue { public *; }
-keepnames public class com.samsung.android.service.health.tracking.data.ServiceDataPoint { public *; }
-keep public class com.samsung.android.service.health.tracking.HealthTracker { public *; }
-keep public class com.samsung.android.service.health.tracking.HealthTracker$* { public *; }
-keep public class com.samsung.android.service.health.tracking.HealthTrackingService { public *; }
-keep public class com.samsung.android.service.health.tracking.ConnectionListener { public *; }
-keep public class com.samsung.android.service.health.tracking.HealthTrackerCapability { public *; }
-keep public class com.samsung.android.service.health.tracking.HealthTrackerException { public *; }
-keep public class com.samsung.android.service.health.tracking.data.DataType { public *; }
-keep public class com.samsung.android.service.health.tracking.data.ExerciseState { public *; }
-keep public class com.samsung.android.service.health.tracking.data.ExerciseType { public *; }
-keep public class com.samsung.android.service.health.tracking.data.PpgType { public *; }
-keep class * implements android.os.Parcelable {
   public static final android.os.Parcelable$Creator *;
}
# 表盘 complication 数据源
# 系统按 manifest 里的类名反射实例化，R8 改名或内联后表盘会提示「数据不可用」
-keep class * extends androidx.wear.watchface.complications.datasource.ComplicationDataSourceService { *; }
-keep class com.weartemp.complication.** { *; }
