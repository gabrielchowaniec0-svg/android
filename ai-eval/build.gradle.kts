plugins { kotlin("jvm") version "2.3.0"; application }
kotlin { jvmToolchain(21) }
dependencies { implementation("com.google.ai.edge.litertlm:litertlm-jvm:0.19.0"); implementation("org.json:json:20240303"); implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2") }
application { mainClass.set("MainKt"); applicationDefaultJvmArgs = listOf("-Xmx2g") }
