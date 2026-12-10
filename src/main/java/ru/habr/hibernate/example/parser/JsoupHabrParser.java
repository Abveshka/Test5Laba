package ru.habr.hibernate.example.parser;

import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jsoup.select.Elements;

@Slf4j
public class JsoupHabrParser implements HabrParser {
    private static final String HABR_URL = "https://habr.com/ru/articles/";

    private static final String CARD_SELECTOR = "article.tm-articles-list__item";
    private static final String TITLE_SELECTOR = "a.tm-title__link span";
    private static final String TITLE_LINK_SELECTOR = "a.tm-title__link";
    private static final String AUTHOR_SELECTOR = "a.tm-user-info__username";
    private static final String DATE_SELECTOR = "time[datetime]";
    private static final String READING_SELECTOR = "span.tm-article-reading-time__label";
    private static final String VIEWS_SELECTOR = "span.tm-icon-counter__value";
    private static final String IMAGE_SELECTOR = "img.lead-image";
    private static final String HUBS_SELECTOR = "a.tm-publication-hub__link";
    private static final String PREVIEW_SELECTOR = "div.article-formatted-body";
    private static final String AUTHOR_STAT_SELECTOR = "div.stat";
    private static final String STAT_COUNTER_SELECTOR = "div.counter";
    private static final String STAT_LABEL_SELECTOR = "div.label";

    private final Map<String, AuthorStats> authorCache = new HashMap<>();

    private record AuthorStats(BigDecimal rating, Integer followers) {
        static final AuthorStats EMPTY = new AuthorStats(null, null);
    }

    @Override
    public List<ParsedPublicationDto> parseArticles() {
        try {
            Document document = Jsoup.connect(HABR_URL)
                    .userAgent("Mozilla/5.0")
                    .timeout(15_000)
                    .get();
            return parse(document);
        } catch (IOException e) {
            log.error("Не удалось загрузить страницу {}: {}", HABR_URL, e.getMessage());
            return List.of();
        }
    }

    public List<ParsedPublicationDto> parse(Document document) {
        List<ParsedPublicationDto> result = new ArrayList<>();
        for (Element card : document.select(CARD_SELECTOR)) {
            try {
                result.add(parseCard(card));
            } catch (Exception e) {
                log.warn("Не удалось разобрать карточку id={}", card.id(), e);
            }
        }
        log.info("На странице разобрано публикаций: {}", result.size());
        return result;
    }

    private ParsedPublicationDto parseCard(Element card) {
        String id = card.id();

        String title = textOf(card, TITLE_SELECTOR);
        if (title.isEmpty()) {
            throw new IllegalStateException("не найдено название");
        }

        String fullTextUrl = urlOf(card, TITLE_LINK_SELECTOR);
        if (fullTextUrl.isEmpty()) {
            throw new IllegalStateException("не найдена ссылка на статью");
        }

        String nickname = textOf(card, AUTHOR_SELECTOR);
        if (nickname.isEmpty()) {
            throw new IllegalStateException("не найден автор");
        }
        String authorUrl = urlOf(card, AUTHOR_SELECTOR);
        AuthorStats stats = loadAuthorStats(authorUrl);

        LocalDateTime publishedAt = parseDate(id, attrOf(card, DATE_SELECTOR, "datetime"));
        if (publishedAt == null) {
            throw new IllegalStateException("не удалось определить дату публикации");
        }

        Integer readingTime = parseNumber(textOf(card, READING_SELECTOR));
        Integer views = parseViews(textOf(card, VIEWS_SELECTOR));
        String imageUrl = extractImageUrl(card);
        String preview = textOf(card, PREVIEW_SELECTOR);

        ParsedPublicationDto.ParsedAuthorDto author =
                new ParsedPublicationDto.ParsedAuthorDto(nickname, nickname, stats.rating(), stats.followers());

        String commentsUrl = fullTextUrl.endsWith("/")
                ? fullTextUrl + "comments/"
                : fullTextUrl + "/comments/";

        List<ParsedPublicationDto.ParsedCommentDto> comments;
        try {
            Document commentsDocument = Jsoup.connect(commentsUrl)
                    .userAgent("Mozilla/5.0")
                    .timeout(15_000)
                    .get();
            comments = parseComments(commentsDocument);
        } catch (IOException e) {
            log.warn("Не удалось загрузить комментарии: {}", commentsUrl, e);
            comments = List.of();
        }
        log.info("Статья {}: комментариев первого уровня: {}", fullTextUrl, comments.size());
        return new ParsedPublicationDto(
                title,
                publishedAt,
                readingTime,
                views,
                preview,
                imageUrl,
                fullTextUrl,
                author,
                parseHubs(card),
                comments
        );
    }

    private List<ParsedPublicationDto.ParsedCommentDto> parseComments(Document document) {
        List<ParsedPublicationDto.ParsedCommentDto> comments = new ArrayList<>();

        Elements elements = document.select("div[data-comment-body]");
        log.info("div[data-comment-body] найдено: {}", elements.size());

        for (Element element : elements) {
            boolean firstLevel = element.classNames().stream()
                    .anyMatch(c -> c.equals("tm-comment-thread__indent_l-0"));
            if (!firstLevel) {
                continue;
            }

            String id = element.attr("data-comment-body");
            if (!id.matches("\\d+")) {
                continue;
            }

            String nickname = textOf(element, "a.tm-user-info__username");
            String date = attrOf(element, "time[datetime]", "datetime");
            String text = textOf(element, "div.tm-comment__body-content");

            if (nickname.isBlank() || text.isBlank()) {
                continue;
            }

            LocalDateTime publishedAt = parseDate(id, date);
            if (publishedAt == null) {
                continue;
            }

            comments.add(new ParsedPublicationDto.ParsedCommentDto(
                    Long.parseLong(id), nickname, publishedAt, text));
        }
        return comments;
    }

    private String textOf(Element card, String selector) {
        Element element = card.selectFirst(selector);
        return element == null ? "" : element.text();
    }

    private String attrOf(Element card, String selector, String attribute) {
        Element element = card.selectFirst(selector);
        return element == null ? "" : element.attr(attribute);
    }

    private String urlOf(Element card, String selector) {
        Element element = card.selectFirst(selector);
        return element == null ? "" : element.absUrl("href");
    }

    private LocalDateTime parseDate(String id, String value) {
        if (value == null || value.isBlank()) {
            log.warn("Публикация {}: не найдена дата", id);
            return null;
        }
        try {
            return Instant.parse(value)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDateTime();
        } catch (DateTimeParseException e) {
            log.warn("Публикация {}: не удалось разобрать дату '{}'", id, value, e);
            return null;
        }
    }

    private int parseNumber(String text) {
        String digits = text.replaceAll("[^0-9]", "");
        return digits.isEmpty() ? 0 : Integer.parseInt(digits);
    }

    private int parseViews(String text) {
        String normalized = text
                .replace(',', '.')
                .replaceAll("[^0-9.KkКкMmМм]", "");
        if (normalized.isEmpty()) {
            return 0;
        }
        double multiplier = 1.0;
        char last = Character.toUpperCase(normalized.charAt(normalized.length() - 1));
        if (last == 'K' || last == 'К') {
            multiplier = 1_000;
            normalized = normalized.substring(0, normalized.length() - 1);
        } else if (last == 'M' || last == 'М') {
            multiplier = 1_000_000;
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        try {
            return (int) Math.round(Double.parseDouble(normalized) * multiplier);
        } catch (NumberFormatException e) {
            log.warn("Не удалось разобрать число просмотров '{}'", text, e);
            return 0;
        }
    }

    private String extractImageUrl(Element card) {
        Element img = card.selectFirst(IMAGE_SELECTOR);
        if (img == null) {
            log.debug("Публикация {}: нет картинки", card.id());
            return null;
        }
        String url = img.absUrl("src");
        return url.isEmpty() ? img.absUrl("data-src") : url;
    }

    private List<ParsedPublicationDto.ParsedCategoryDto> parseHubs(Element card) {
        List<ParsedPublicationDto.ParsedCategoryDto> hubs = new ArrayList<>();
        for (Element link : card.select(HUBS_SELECTOR)) {
            Element name = link.selectFirst("span");
            if (name == null) {
                continue;
            }
            String slug = extractSlug(link.attr("href"));
            if (!slug.isEmpty()) {
                hubs.add(new ParsedPublicationDto.ParsedCategoryDto(slug, name.text()));
            }
        }
        return hubs;
    }

    // "/ru/hubs/java/"                  -> "java"
    // "/ru/companies/speshu_ai/articles/" -> "company_speshu_ai"
    private String extractSlug(String href) {
        String path = href;
        int query = path.indexOf('?');
        if (query >= 0) {
            path = path.substring(0, query);
        }
        path = path.replaceAll("^/+|/+$", "");
        if (path.startsWith("ru/") || path.startsWith("en/")) {
            path = path.substring(3);
        }

        String[] parts = path.split("/");
        if (parts.length >= 2 && parts[0].equals("hubs")) {
            return parts[1];
        }
        if (parts.length >= 2 && parts[0].equals("companies")) {
            return "company_" + parts[1];
        }
        return path.replace('/', '_');
    }

    private AuthorStats loadAuthorStats(String authorUrl) {
        if (authorUrl == null || authorUrl.isEmpty()) {
            return AuthorStats.EMPTY;
        }
        return authorCache.computeIfAbsent(authorUrl, this::fetchAuthorStats);
    }

    private AuthorStats fetchAuthorStats(String authorUrl) {
        try {
            Document profile = Jsoup.connect(authorUrl)
                    .userAgent("Mozilla/5.0")
                    .timeout(15_000)
                    .get();

            BigDecimal rating = null;
            Integer followers = null;

            for (Element stat : profile.select(AUTHOR_STAT_SELECTOR)) {
                String label = textOf(stat, STAT_LABEL_SELECTOR).toLowerCase();
                String counter = textOf(stat, STAT_COUNTER_SELECTOR);
                if (counter.isEmpty()) {
                    continue;
                }
                if (label.contains("рейтинг")) {
                    rating = parseDecimal(counter);
                } else if (label.contains("подписчик")) {
                    followers = parseViews(counter);
                }
            }
            log.debug("Автор {}: рейтинг={}, подписчики={}", authorUrl, rating, followers);
            return new AuthorStats(rating, followers);
        } catch (IOException e) {
            log.warn("Не удалось загрузить профиль {}: {}", authorUrl, e.getMessage());
            return AuthorStats.EMPTY;
        }
    }

    private BigDecimal parseDecimal(String text) {
        String normalized = text
                .replace('−', '-')
                .replace(',', '.')
                .replaceAll("[^0-9.\\-]", "");
        if (normalized.isEmpty() || normalized.equals("-") || normalized.equals(".")) {
            return null;
        }
        try {
            return new BigDecimal(normalized);
        } catch (NumberFormatException e) {
            log.warn("Не удалось разобрать число '{}'", text, e);
            return null;
        }
    }
}