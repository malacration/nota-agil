import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion

plugins {
	kotlin("jvm") version "2.4.21"
	kotlin("plugin.spring") version "2.4.21"
	id("org.springframework.boot") version "4.2.0"
	id("io.spring.dependency-management") version "1.1.7"
	id("org.owasp.dependencycheck") version "12.2.2"
}

group = "br.andrew"
version = "0.0.1-SNAPSHOT"
description = "Demo project for Spring Boot"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(21)
	}
}

repositories {
	mavenCentral()
}

// Dependency vulnerability gate (same policy as sap-rovema): fails on CVSS >= 7.
// NVD API key is optional and comes from the NVD_API_KEY env var (CI secret).
dependencyCheck {
	failBuildOnCVSS = 7.0f
	failOnError = true
	skipTestGroups = false
	formats = listOf("HTML", "JSON")
	// Falsos positivos de CPE e a supressao temporaria do Axis 1.4 (expira em 2027-01-05), justificados no proprio arquivo.
	suppressionFile = "config/dependency-check-suppressions.xml"
	System.getenv("NVD_API_KEY")?.takeIf { it.isNotBlank() }?.let { nvd.apiKey = it }
	// CI updates the NVD data in its own step (dependencyCheckUpdate) and analyzes with
	// -PnvdAutoUpdate=false, so the cache is only saved after a complete update.
	providers.gradleProperty("nvdAutoUpdate").orNull?.let { autoUpdate = it.toBoolean() }
}

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("org.springframework.boot:spring-boot-starter-webservices")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-data-mongodb")

//	implementation("org.springframework.cloud:spring-cloud-starter-openfeign")

    implementation("io.jsonwebtoken:jjwt-api:0.12.7")
    implementation("io.jsonwebtoken:jjwt-impl:0.12.7")
    implementation("io.jsonwebtoken:jjwt-jackson:0.12.7")

	// Jackson 3 (tools.jackson.*), versao do BOM do Boot 4. As anotacoes continuam em
	// com.fasterxml.jackson.annotation; o jjwt-jackson ainda traz o databind 2.x (versao do BOM).
	implementation("tools.jackson.module:jackson-module-kotlin")
	implementation("org.jetbrains.kotlin:kotlin-reflect")

    implementation("io.micrometer:micrometer-tracing-bridge-brave")

    //WSDL
    implementation("org.apache.axis:axis:1.7.9")
    implementation("org.apache.axis:axis-jaxrpc:1.4")
    implementation("org.apache.axis:axis-saaj:1.4")
    implementation("axis:axis-wsdl4j:1.5.1")
    implementation("javax.xml:jaxrpc-api:1.1")
    implementation("commons-discovery:commons-discovery:0.5"){
        exclude("commons-logging")
    }
    implementation("org.apache.tika:tika-core:3.3.3")

	developmentOnly("org.springframework.boot:spring-boot-devtools")


    testImplementation("org.springframework.boot:spring-boot-starter-test")
	// Boot 4: @WebMvcTest/MockMvc auto-config ficam em modulos de teste proprios.
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("org.springframework.boot:spring-boot-starter-security-test")
	testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
	compilerOptions {
		freeCompilerArgs.addAll("-Xjsr305=strict", "-Xannotation-default-target=param-property")
	}
}

// O plugin Kotlin cria a kotlinAbiValidationCompatClasspath (validacao de ABI, nao usada aqui) com
// kotlin-build-tools-impl "strictly 2.4.0", versao com CVE-2026-53914 (corrigida na 2.4.20). Nao vai
// para o jar, mas o dependency-check analisa a configuracao; alinhamos com o compilador do projeto.
configurations.matching { it.name == "kotlinAbiValidationCompatClasspath" }.configureEach {
	resolutionStrategy.dependencySubstitution {
		listOf("kotlin-build-tools-impl", "kotlin-build-tools-cri-impl", "kotlin-compiler-runner").forEach {
			substitute(module("org.jetbrains.kotlin:$it"))
				.using(module("org.jetbrains.kotlin:$it:${getKotlinPluginVersion()}"))
				.because("CVE-2026-53914: build tools < 2.4.20")
		}
	}
}

tasks.withType<Test> {
	useJUnitPlatform()
}

val wsdlDir = "$projectDir/src/generated/java"

tasks.named("assemble") {
    dependsOn(tasks.named("import-ws"))
}

tasks.named("compileKotlin") {
    dependsOn(tasks.named("import-ws"))
}

tasks.buildDependents {
    dependsOn(tasks.named("import-ws"))
}

tasks.register("import-ws") {
    val packgePrefix = "br.andrew.wsdl"
    // A geracao so precisa repetir quando um WSDL ou suas dependencias mudarem.
    inputs.files(fileTree("src/main/resources/wsdl"))
    outputs.dir(wsdlDir)
    fileTree("src/main/resources/wsdl").forEach{ file ->
        val packageName = file.nameWithoutExtension
        doLast {
            javaexec {
                mainClass.set("org.apache.axis.wsdl.WSDL2Java")
//				configurations.implementation.get().isCanBeResolved = true
                classpath = files(
                    configurations.runtimeClasspath.get().files,
//					configurations.implementation.get().files,
                    configurations.annotationProcessor.get().files
                )
                args = listOf("-o","$wsdlDir", "-p","$packgePrefix.$packageName", file.absolutePath,)
            }
        }
    }
}

configurations.all {
    resolutionStrategy {
        eachDependency {
            if (requested.group == "org.apache.axis") {
                useVersion("1.4")
            }
        }
    }
}

sourceSets {
    main {
        java {
            srcDirs(wsdlDir)
        }
    }
}
