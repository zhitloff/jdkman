package dev.jdkman.catalog;

import java.util.List;

/** Built-in vendor definitions written to {@code vendors.json} on first run. */
public final class VendorDefinitions {

    private VendorDefinitions() {
    }

    public static List<VendorDefinition> defaults() {
        return List.of(
                new VendorDefinition(
                        "adoptium", "temurin", "Eclipse Temurin", "eclipse",
                        "https://api.adoptium.net",
                        List.of("temurin", "adoptium", "adoptopenjdk"),
                        List.of(), "", "", "tag", "", ""),
                new VendorDefinition(
                        "zulu", "zulu", "Azul Zulu", "azul",
                        "https://api.azul.com/metadata/v1",
                        List.of("zulu", "azul"),
                        List.of(), "", "", "tag", "", ""),
                new VendorDefinition(
                        "corretto", "corretto", "Amazon Corretto", "amazon",
                        "https://corretto.aws",
                        List.of("corretto", "amazon"),
                        List.of(8, 11, 17, 21, 25, 27), "", "", "tag", "", ""),
                new VendorDefinition(
                        "microsoft", "microsoft", "Microsoft OpenJDK", "microsoft",
                        "https://aka.ms",
                        List.of("microsoft", "ms"),
                        List.of(8, 11, 17, 21, 25, 27), "", "", "tag", "", ""),
                new VendorDefinition(
                        "github", "sap_machine", "SAP Machine", "SAP",
                        "",
                        List.of("sap_machine", "sapmachine", "sap"),
                        List.of(), "SAP/SapMachine", "", "tag", "sapmachine-", ""),
                new VendorDefinition(
                        "github", "semeru", "IBM Semeru", "ibmruntimes",
                        "",
                        List.of("semeru", "ibm"),
                        List.of(8, 11, 17, 21, 25),
                        "", "ibmruntimes/semeru{major}-binaries", "tag", "jdk-", ""),
                new VendorDefinition(
                        "github", "graalvm", "GraalVM Community", "graalvm",
                        "",
                        List.of("graalvm", "graalvm_community"),
                        List.of(), "graalvm/graalvm-ce-builds", "", "first", "",
                        "-(\\d+\\.\\d+\\.\\d+(?:\\.\\d+)?)_"),
                new VendorDefinition(
                        "github", "liberica", "BellSoft Liberica", "bell-sw",
                        "",
                        List.of("liberica", "bellsoft"),
                        List.of(), "bell-sw/Liberica", "", "tag", "", ""),
                new VendorDefinition(
                        "github", "dragonwell", "Alibaba Dragonwell", "dragonwell-project",
                        "",
                        List.of("dragonwell", "alibaba"),
                        List.of(8, 11, 17, 21),
                        "", "dragonwell-project/dragonwell{major}", "dragonwell", "", ""),
                new VendorDefinition(
                        "github", "kona", "Tencent Kona", "Tencent",
                        "",
                        List.of("kona", "tencent"),
                        List.of(8, 11, 17, 21, 25),
                        "", "Tencent/TencentKona-{major}", "kona", "", ""));
    }
}
