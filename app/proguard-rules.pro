# Les modèles sérialisés sont lus par leurs sérialiseurs générés (kotlinx.serialization).
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class io.github.tgoeury.escarcelle.data.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class io.github.tgoeury.escarcelle.data.**$$serializer { *; }
# Retrofit lit les signatures génériques des méthodes suspendues.
-keepattributes Signature
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keep interface io.github.tgoeury.escarcelle.data.remote.EscarcelleApi { *; }
