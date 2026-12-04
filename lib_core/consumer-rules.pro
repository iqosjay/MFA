-keepclasseswithmembernames class com.roy.android.mfa.core.** {
    native <methods>;
}

-keep class com.roy.android.mfa.core.StoredAccount {
    <init>(java.lang.String, java.lang.String, java.lang.String, byte[]);
}
