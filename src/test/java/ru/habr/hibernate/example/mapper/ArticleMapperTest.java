package ru.habr.hibernate.example.mapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.dto.ParsedPublicationDto.ParsedAuthorDto;
import ru.habr.hibernate.example.entity.Author;
import ru.habr.hibernate.example.entity.Category;
import ru.habr.hibernate.example.entity.Info;
import ru.habr.hibernate.example.entity.Publication;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class ArticleMapperTest {

    private static final String TITLE = "Тестовая статья";
    private static final LocalDateTime PUBLISHED_AT = LocalDateTime.of(2025, 1, 15, 10, 30);
    private static final int READING_TIME = 7;
    private static final int VIEWS_COUNT = 1500;
    private static final String PREVIEW = "Превью статьи";
    private static final String IMAGE_URL = "https://habr.com/img/1.png";
    private static final String FULL_TEXT_URL = "https://habr.com/ru/articles/1/";

    private PublicationMapper mapper;
    private Author author;
    private Category java;
    private Category hibernate;
    private Map<String, Category> categoriesBySlug;
    private Publication publication;

    @BeforeEach
    void setUp() {
        mapper = new PublicationMapper();

        ParsedPublicationDto dto = new ParsedPublicationDto(
                TITLE,
                PUBLISHED_AT,
                READING_TIME,
                VIEWS_COUNT,
                PREVIEW,
                IMAGE_URL,
                FULL_TEXT_URL,
                new ParsedAuthorDto("tester", "Тестер", new BigDecimal("12.50"), 100),
                List.of(),
                List.of()
        );

        author = new Author();
        author.setNickname("tester");
        author.setName("Тестер");

        java = category("java", "Java");
        hibernate = category("hibernate", "Hibernate");
        categoriesBySlug = Map.of("java", java, "hibernate", hibernate);

        publication = mapper.toEntity(dto, author, new HashSet<>(Set.of(java, hibernate)));
    }

    // ---------- простые поля Publication и Info ----------

    static Stream<Arguments> copiedFields() {
        return Stream.of(
                arguments("title", (Function<Publication, Object>) Publication::getTitle, TITLE),
                arguments("publishedAt", (Function<Publication, Object>) Publication::getPublishedAt, PUBLISHED_AT),
                arguments("readingTime", (Function<Publication, Object>) Publication::getReadingTime, READING_TIME),
                arguments("viewsCount", (Function<Publication, Object>) Publication::getViewsCount, VIEWS_COUNT),
                arguments("previewText", (Function<Publication, Object>) Publication::getPreviewText, PREVIEW),
                arguments("info.imageUrl", (Function<Publication, Object>) p -> p.getInfo().getImageUrl(), IMAGE_URL),
                arguments("info.fullTextUrl", (Function<Publication, Object>) p -> p.getInfo().getFullTextUrl(), FULL_TEXT_URL)
        );
    }

    @ParameterizedTest(name = "toEntity копирует поле {0}")
    @MethodSource("copiedFields")
    void toEntity_shouldCopyField(String fieldName, Function<Publication, Object> getter, Object expected) {
        assertThat(getter.apply(publication)).isEqualTo(expected);
    }

    // ---------- Publication <-> Info 1:1 ----------

    @Test
    @DisplayName("toEntity: создаёт Info")
    void toEntity_shouldCreateInfo() {
        assertThat(publication.getInfo()).isNotNull();
    }

    @Test
    @DisplayName("toEntity: Info ссылается на свою Publication")
    void toEntity_shouldSetPublicationInInfo() {
        assertThat(publication.getInfo().getPublication()).isSameAs(publication);
    }

    // ---------- Publication <-> Author 1:N ----------

    @Test
    @DisplayName("toEntity: у Publication установлен автор")
    void toEntity_shouldSetAuthorInPublication() {
        assertThat(publication.getAuthor()).isSameAs(author);
    }

    @Test
    @DisplayName("toEntity: Publication добавлена в список автора ровно один раз")
    void toEntity_shouldAddPublicationToAuthorOnce() {
        assertThat(author.getPublications()).singleElement().isSameAs(publication);
    }

    // ---------- Publication <-> Category N:M ----------

    @Test
    @DisplayName("toEntity: у Publication все переданные категории")
    void toEntity_shouldSetAllCategoriesInPublication() {
        assertThat(publication.getCategories()).containsExactlyInAnyOrder(java, hibernate);
    }

    @ParameterizedTest(name = "в категории {0} лежит ровно эта Publication")
    @ValueSource(strings = {"java", "hibernate"})
    void toEntity_shouldAddPublicationToEachCategory(String slug) {
        assertThat(categoriesBySlug.get(slug).getPublications()).singleElement().isSameAs(publication);
    }

    private static Category category(String slug, String title) {
        Category category = new Category();
        category.setSlug(slug);
        category.setTitle(title);
        return category;
    }

    @Nested
    @DisplayName("update: обновление существующей публикации")
    class Update {

        private static final Long PUBLICATION_ID = 42L;
        private static final Long INFO_ID = 7L;

        private static final String NEW_TITLE = "Новый заголовок";
        private static final LocalDateTime NEW_PUBLISHED_AT = LocalDateTime.of(2025, 2, 20, 12, 0);
        private static final int NEW_READING_TIME = 15;
        private static final int NEW_VIEWS_COUNT = 9999;
        private static final String NEW_PREVIEW = "Новое превью";
        private static final String NEW_IMAGE_URL = "https://habr.com/img/new.png";
        private static final String NEW_FULL_TEXT_URL = "https://habr.com/ru/articles/new/";

        private Publication existing;

        @BeforeEach
        void setUpExisting() {
            Info info = new Info();
            info.setId(INFO_ID);
            info.setImageUrl("https://habr.com/img/old.png");
            info.setFullTextUrl("https://habr.com/ru/articles/old/");

            existing = new Publication();
            existing.setId(PUBLICATION_ID);
            existing.setTitle("Старый заголовок");
            existing.setPublishedAt(LocalDateTime.of(2024, 1, 1, 0, 0));
            existing.setReadingTime(1);
            existing.setViewsCount(1);
            existing.setPreviewText("Старое превью");
            existing.setInfo(info);

            ParsedPublicationDto newData = new ParsedPublicationDto(
                    NEW_TITLE,
                    NEW_PUBLISHED_AT,
                    NEW_READING_TIME,
                    NEW_VIEWS_COUNT,
                    NEW_PREVIEW,
                    NEW_IMAGE_URL,
                    NEW_FULL_TEXT_URL,
                    new ParsedAuthorDto("tester", "Тестер", new BigDecimal("12.50"), 100),
                    List.of(),
                    List.of()
            );

            mapper.update(existing, newData, author, new HashSet<>(Set.of(java, hibernate)));
        }

        // ---------- первичные ключи не потеряны ----------

        static Stream<Arguments> primaryKeys() {
            return Stream.of(
                    arguments("publication.id", (Function<Publication, Object>) Publication::getId, PUBLICATION_ID),
                    arguments("info.id", (Function<Publication, Object>) p -> p.getInfo().getId(), INFO_ID)
            );
        }

        @ParameterizedTest(name = "update сохраняет {0}")
        @MethodSource("primaryKeys")
        void update_shouldKeepPrimaryKey(String keyName, Function<Publication, Object> getter, Object expected) {
            assertThat(getter.apply(existing)).isEqualTo(expected);
        }


        static Stream<Arguments> updatedFields() {
            return Stream.of(
                    arguments("title", (Function<Publication, Object>) Publication::getTitle, NEW_TITLE),
                    arguments("publishedAt", (Function<Publication, Object>) Publication::getPublishedAt, NEW_PUBLISHED_AT),
                    arguments("readingTime", (Function<Publication, Object>) Publication::getReadingTime, NEW_READING_TIME),
                    arguments("viewsCount", (Function<Publication, Object>) Publication::getViewsCount, NEW_VIEWS_COUNT),
                    arguments("previewText", (Function<Publication, Object>) Publication::getPreviewText, NEW_PREVIEW),
                    arguments("info.imageUrl", (Function<Publication, Object>) p -> p.getInfo().getImageUrl(), NEW_IMAGE_URL),
                    arguments("info.fullTextUrl", (Function<Publication, Object>) p -> p.getInfo().getFullTextUrl(), NEW_FULL_TEXT_URL)
            );
        }

        @ParameterizedTest(name = "update обновляет поле {0}")
        @MethodSource("updatedFields")
        void update_shouldUpdateField(String fieldName, Function<Publication, Object> getter, Object expected) {
            assertThat(getter.apply(existing)).isEqualTo(expected);
        }
    }
}