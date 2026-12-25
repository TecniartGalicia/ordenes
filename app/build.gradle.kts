// Solo herramientas de compilación (no van en la app): el plugin de Android trae versiones con fallos
// conocidos de estas librerías (alertas de Dependabot). Se suben a la primera versión corregida.
buildscript {
    dependencies {
        constraints {
            classpath("com.google.guava:guava:33.7.2-jre") { because("Dependabot: guava <= 33.7.1") }
            classpath("com.google.protobuf:protobuf-java:3.25.5") { because("Dependabot: protobuf < 3.25.5") }
            classpath("com.google.protobuf:protobuf-kotlin:3.25.5") { because("Dependabot: protobuf < 3.25.5") }
            classpath("org.bitbucket.b_c:jose4j:0.9.6") { because("Dependabot: jose4j < 0.9.6") }
            classpath("org.jdom:jdom2:2.0.6.1") { because("Dependabot: jdom2 < 2.0.6.1") }
            classpath("org.bouncycastle:bcprov-jdk18on:1.85") { because("Dependabot: bouncycastle < 1.85") }
            classpath("org.bouncycastle:bcpkix-jdk18on:1.85") { because("Dependabot: bouncycastle < 1.85") }
            classpath("org.bouncycastle:bcutil-jdk18on:1.85") { because("misma versión que bcprov") }
            classpath("org.apache.commons:commons-lang3:3.18.0") { because("Dependabot: commons-lang3 < 3.18.0") }
            classpath("org.apache.httpcomponents:httpclient:4.5.14") { because("Dependabot: httpclient < 4.5.13") }
            classpath("org.apache.commons:commons-compress:1.27.1") { because("Dependabot: commons-compress < 1.26") }
            classpath("io.netty:netty-codec-http:4.1.137.Final") { because("Dependabot: netty <= 4.1.136") }
            classpath("io.netty:netty-codec-http2:4.1.137.Final") { because("Dependabot: netty <= 4.1.135") }
            classpath("io.netty:netty-handler:4.1.137.Final") { because("Dependabot: netty <= 4.1.136") }
            classpath("io.netty:netty-handler-proxy:4.1.137.Final") { because("Dependabot: netty <= 4.1.132") }
            classpath("io.netty:netty-codec:4.1.137.Final") { because("Dependabot: netty < 4.1.136") }
            classpath("io.netty:netty-common:4.1.137.Final") { because("Dependabot: netty < 4.1.118") }
        }
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
