package ru.habr.hibernate.example.parser;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.dto.ParsedPublicationDto.ParsedAuthorDto;
import ru.habr.hibernate.example.dto.ParsedPublicationDto.ParsedCategoryDto;
import ru.habr.hibernate.example.dto.ParsedPublicationDto.ParsedCommentDto;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class JsoupHabrParserTest {

    private static final String BASE_URL = "https://habr.com/ru/articles/";
    private static final String DATE = "2025-01-15T10:30:00.000Z";

    // ---------- скачанные страницы из src/test/resources/parser ----------

    @Nested
    @DisplayName("Сохранённые страницы Хабра")
    class SavedPages {

        private Document articles;
        private List<ParsedPublicationDto> result;

        @BeforeEach
        void setUp() {
            articles = resource("articles.html", BASE_URL);
            var parser = new JsoupHabrParser(url -> {
                if (url.equals(BASE_URL)) {
                    return articles;
                }
                if (url.endsWith("/comments/")) {
                    return resource("comments.html", url);
                }
                if (url.contains("/users/")) {
                    return resource("author.html", url);
                }
                throw new IOException("Неожиданный запрос: " + url);
            });
            result = parser.parseArticles();
        }

        @Test
        @DisplayName("со страницы разобраны публикации")
        void shouldParseSomething() {
            assertThat(result).isNotEmpty();
        }

        @Test
        @DisplayName("разобраны все карточки")
        void shouldParseAllCards() {
            assertThat(result).hasSize(articles.select("article.tm-articles-list__item").size());
        }

        static Stream<Arguments> requiredProperties() {
            return Stream.of(
                    arguments("есть название",
                            (Predicate<ParsedPublicationDto>) p -> !p.title().isBlank()),
                    arguments("ссылка ведёт на Хабр",
                            (Predicate<ParsedPublicationDto>) p -> p.fullTextUrl().startsWith("https://habr.com/")),
                    arguments("есть ник автора",
                            (Predicate<ParsedPublicationDto>) p -> !p.author().nickname().isBlank()),
                    arguments("есть рейтинг автора",
                            (Predicate<ParsedPublicationDto>) p -> p.author().rating() != null),
                    arguments("есть комментарии",
                            (Predicate<ParsedPublicationDto>) p -> !p.comments().isEmpty())
            );
        }

        @ParameterizedTest(name = "у каждой публикации {0}")
        @MethodSource("requiredProperties")
        void shouldFillProperty(String description, Predicate<ParsedPublicationDto> property) {
            assertThat(result).allMatch(property);
        }
    }

    // ---------- проверяем точные значения ----------

    @Nested
    @DisplayName("Точные значения и крайние случаи")
    class SmallHtml {

        private final List<String> requested = new ArrayList<>();

        private final JsoupHabrParser parser = new JsoupHabrParser(url -> {
            requested.add(url);
            if (url.endsWith("/comments/")) {
                return Jsoup.parse(comment(1, 0) + comment(2, 1), url);
            }
            return Jsoup.parse("""
                    <div class="stat"><div class="counter">12,5</div><div class="label">Рейтинг</div></div>
                    <div class="stat"><div class="counter">1,2K</div><div class="label">Подписчики</div></div>
                    """, url);
        });

        static Stream<Arguments> parsedFields() {
            return Stream.of(
                    field("title", ParsedPublicationDto::title, "Заголовок"),
                    field("publishedAt", ParsedPublicationDto::publishedAt, localDate()),
                    field("readingTime", ParsedPublicationDto::readingTime, 7),
                    field("viewsCount", ParsedPublicationDto::viewsCount, 1500),
                    field("previewText", ParsedPublicationDto::previewText, "Превью"),
                    field("imageUrl", ParsedPublicationDto::imageUrl, "https://habr.com/img/1.png"),
                    field("fullTextUrl", ParsedPublicationDto::fullTextUrl, "https://habr.com/ru/articles/1/"),
                    field("author", ParsedPublicationDto::author,
                            new ParsedAuthorDto("tester", "tester", new BigDecimal("12.5"), 1200)),
                    field("categories", ParsedPublicationDto::categories,
                            List.of(new ParsedCategoryDto("java", "Java"),
                                    new ParsedCategoryDto("company_acme", "Acme"))),
                    field("comments (только первый уровень)", ParsedPublicationDto::comments,
                            List.of(new ParsedCommentDto(1L, "reader", localDate(), "Текст")))
            );
        }

        private static Arguments field(String name,
                                       Function<ParsedPublicationDto, Object> getter,
                                       Object expected) {
            return arguments(name, getter, expected);
        }

        @ParameterizedTest(name = "разбирается поле {0}")
        @MethodSource("parsedFields")
        void shouldParseField(String name, Function<ParsedPublicationDto, Object> getter, Object expected) {
            var publication = parser.parse(page(card(1, "Заголовок", "1,5K"))).get(0);

            assertThat(getter.apply(publication)).isEqualTo(expected);
        }

        @ParameterizedTest(name = "просмотры «{0}» -> {1}")
        @CsvSource({"950, 950", "1.5K, 1500", "'2,3К', 2300", "2M, 2000000", "'', 0"})
        void shouldParseViews(String text, int expected) {
            var publication = parser.parse(page(card(1, "Заголовок", text))).get(0);

            assertThat(publication.viewsCount()).isEqualTo(expected);
        }

        @Test
        @DisplayName("карточка без названия пропускается, остальные разбираются")
        void shouldSkipBrokenCard() {
            var result = parser.parse(page(card(1, "", "1") + card(2, "Хорошая", "1")));

            assertThat(result).extracting(ParsedPublicationDto::title).containsExactly("Хорошая");
        }

        @Test
        @DisplayName("профиль одного автора загружается один раз")
        void shouldCacheAuthor() {
            parser.parse(page(card(1, "Первая", "1") + card(2, "Вторая", "1")));

            assertThat(requested).filteredOn(url -> url.contains("/users/")).hasSize(1);
        }
    }


    // ---------- вспомогательные методы ----------

    private static Document resource(String name, String baseUrl) {
        try (InputStream in = Objects.requireNonNull(
                JsoupHabrParserTest.class.getResourceAsStream("/parser/" + name),
                "Нет файла src/test/resources/parser/" + name)) {
            return Jsoup.parse(in, "UTF-8", baseUrl);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Document page(String html) {
        return Jsoup.parse(html, BASE_URL);
    }

    private static String card(int id, String title, String views) {
        return """
                <article class="tm-articles-list__item" id="%d">
                  <a class="tm-user-info__username" href="/ru/users/tester/">tester</a>
                  <time datetime="%s"></time>
                  <a class="tm-title__link" href="/ru/articles/%d/"><span>%s</span></a>
                  <span class="tm-article-reading-time__label">7 мин</span>
                  <span class="tm-icon-counter__value">%s</span>
                  <img class="lead-image" src="/img/1.png">
                  <div class="article-formatted-body">Превью</div>
                  <a class="tm-publication-hub__link" href="/ru/hubs/java/"><span>Java</span></a>
                  <a class="tm-publication-hub__link" href="/ru/companies/acme/articles/"><span>Acme</span></a>
                </article>
                """.formatted(id, DATE, id, title, views);
    }

    private static String comment(int id, int level) {
        return """
                <div data-comment-body="%d" class="tm-comment-thread__indent_l-%d">
                  <a class="tm-user-info__username">reader</a>
                  <time datetime="%s"></time>
                  <div class="tm-comment__body-content">Текст</div>
                </div>
                """.formatted(id, level, DATE);
    }

    private static LocalDateTime localDate() {
        return LocalDateTime.ofInstant(Instant.parse(DATE), ZoneId.systemDefault());
    }
}