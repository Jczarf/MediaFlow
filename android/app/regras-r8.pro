# O Python chama estes objetos pelo nome dos métodos (cancelado, informar, sondar, compativel).
-keep class com.mediaflow.android.motor.** { public *; }
# O Chaquopy liga Java e Python por reflexão e JNI.
-keep class com.chaquo.python.** { *; }
# Sem renomear: os registros de diagnóstico e os relatórios de falha continuam legíveis.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
# Dependências opcionais do OkHttp, que não vão no app.
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
