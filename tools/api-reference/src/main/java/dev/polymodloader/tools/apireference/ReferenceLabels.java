package dev.polymodloader.tools.apireference;

/**
 * The words {@link MarkdownDoclet} writes around the Javadoc text, in one site language. The Javadoc
 * itself is English and is copied as written in every language.
 */
record ReferenceLabels(
        String typeCount,
        String generatedTitle,
        String generatedNote,
        String typesHeader,
        String stability,
        String componentsHeader,
        String constantsHeader,
        String fieldsHeader,
        String supertypes,
        String parametersHeader,
        String returns,
        String throwsLabel,
        String inheritedDoc,
        String functionalInterface,
        String interfaceKind,
        String annotationKind,
        String enumKind,
        String recordKind,
        String abstractClassKind,
        String classKind) {

    static final ReferenceLabels ENGLISH = new ReferenceLabels(
            "%d types",
            "Generated",
            "This page is generated from the source's Javadoc by `./gradlew apiReference`. Do not edit it;"
                    + " fix the source comment and generate it again.",
            "| Type | Kind | Description |",
            "Stability",
            "| Component | Type | Description |",
            "| Constant | Description |",
            "| Constant or field | Type | Description |",
            "Supertypes",
            "| Parameter | Type | Description |",
            "Returns",
            "Throws",
            "(see the supertype's description)",
            "functional interface",
            "interface",
            "annotation",
            "enum",
            "record",
            "abstract class",
            "class");

    static final ReferenceLabels KOREAN = new ReferenceLabels(
            "%d개 형식",
            "자동 생성",
            "이 페이지는 소스의 Javadoc에서 `./gradlew apiReference`로 만든 것입니다. 설명은 코드에 적힌 영어 그대로입니다."
                    + " 직접 고치지 말고 소스의 주석을 고친 뒤 다시 만드세요.",
            "| 형식 | 종류 | 설명 |",
            "안정성",
            "| 구성 요소 | 타입 | 설명 |",
            "| 상수 | 설명 |",
            "| 상수·필드 | 타입 | 설명 |",
            "상위 형식",
            "| 인자 | 타입 | 설명 |",
            "반환",
            "예외",
            "(상위 형식의 설명 참고)",
            "함수형 인터페이스",
            "인터페이스",
            "애너테이션",
            "열거형",
            "레코드",
            "추상 클래스",
            "클래스");

    /** The labels for a site locale: {@code en} or {@code ko}. */
    static ReferenceLabels forLocale(String locale) {
        return switch (locale) {
            case "en" -> ENGLISH;
            case "ko" -> KOREAN;
            default -> throw new IllegalArgumentException("No API reference labels for locale " + locale);
        };
    }
}
