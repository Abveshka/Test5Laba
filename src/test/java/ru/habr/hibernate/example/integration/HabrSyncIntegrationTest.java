package ru.habr.hibernate.example.integration;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.dto.ParsedPublicationDto.ParsedAuthorDto;
import ru.habr.hibernate.example.dto.ParsedPublicationDto.ParsedCategoryDto;
import ru.habr.hibernate.example.dto.ParsedPublicationDto.ParsedCommentDto;
import ru.habr.hibernate.example.mapper.AuthorMapper;
import ru.habr.hibernate.example.mapper.CategoryMapper;
import ru.habr.hibernate.example.mapper.CommentMapper;
import ru.habr.hibernate.example.mapper.PublicationMapper;
import ru.habr.hibernate.example.repository.*;
import ru.habr.hibernate.example.service.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class HabrSyncIntegrationTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2025, 1, 15, 10, 30);

    private static final ParsedCategoryDto JAVA = new ParsedCategoryDto("java", "Java");
    private static final ParsedCategoryDto HIBERNATE = new ParsedCategoryDto("hibernate", "Hibernate");
    private static final ParsedCategoryDto SPRING = new ParsedCategoryDto("spring", "Spring");

    private static SessionFactory sessionFactory;
    private HabrSyncService syncService;

    @BeforeAll
    static void createSessionFactory() {
        sessionFactory = new Configuration().configure("hibernate.cfg.xml").buildSessionFactory();
    }

    @AfterAll
    static void closeSessionFactory() {
        sessionFactory.close(); // create-drop: схема удаляется здесь
    }

    @BeforeEach
    void setUp() {
        clearDatabase();

        syncService = new HabrSyncService(
                new TransactionRunner(sessionFactory),
                new AuthorSyncService(new AuthorRepository(sessionFactory), new AuthorMapper()),
                new CategorySyncService(new CategoryRepository(sessionFactory), new CategoryMapper()),
                new CommentSyncService(new CommentRepository(sessionFactory), new CommentMapper()),
                new PublicationSyncService(new PublicationRepository(sessionFactory), new PublicationMapper())
        );
    }

    // ---------- 1. Первичное сохранение (Insert) ----------

    @Nested
    @DisplayName("Первичное сохранение двух статей с общим автором и общей категорией")
    class Insert {

        @BeforeEach
        void run() {
            ParsedAuthorDto sharedAuthor = new ParsedAuthorDto("shared", "Общий автор", new BigDecimal("10.00"), 50);

            ParsedPublicationDto first = dto("first", "Первая", 100, sharedAuthor,
                    List.of(JAVA, HIBERNATE),
                    List.of(comment(1L), comment(2L)));
            ParsedPublicationDto second = dto("second", "Вторая", 200, sharedAuthor,
                    List.of(JAVA, SPRING),
                    List.of(comment(3L)));

            syncService.saveOrUpdateArticles(List.of(first, second));
        }

        static Stream<Arguments> expectedRows() {
            return Stream.of(
                    arguments("publications", 2L),
                    arguments("infos", 2L),
                    arguments("authors", 1L),
                    arguments("categories", 3L),
                    arguments("publication_categories", 4L),
                    arguments("comments", 3L)
            );
        }

        @ParameterizedTest(name = "таблица {0}: {1} строк")
        @MethodSource("expectedRows")
        void shouldHaveExpectedRows(String table, long expected) {
            assertThat(countRows(table)).isEqualTo(expected);
        }
    }

    // ---------- 2. Повторная синхронизация (Update / Idempotency) ----------

    @Nested
    @DisplayName("Повторная синхронизация той же статьи с новыми просмотрами и рейтингом автора")
    class Resync {

        @BeforeEach
        void run() {
            syncService.saveOrUpdateArticles(List.of(
                    dto("same", "Заголовок", 100,
                            new ParsedAuthorDto("author", "Автор", new BigDecimal("10.00"), 50),
                            List.of(JAVA), List.of(comment(1L)))));

            syncService.saveOrUpdateArticles(List.of(
                    dto("same", "Заголовок", 500,
                            new ParsedAuthorDto("author", "Автор", new BigDecimal("25.50"), 80),
                            List.of(JAVA), List.of(comment(1L)))));
        }

        @Test
        @DisplayName("просмотры обновлены")
        void shouldUpdateViews() {
            assertThat(singleValue("select p.viewsCount from Publication p", Integer.class)).isEqualTo(500);
        }

        @Test
        @DisplayName("рейтинг автора обновлён")
        void shouldUpdateAuthorRating() {
            assertThat(singleValue("select a.rating from Author a", BigDecimal.class))
                    .isEqualByComparingTo("25.50");
        }

        static Stream<Arguments> expectedRows() {
            return Stream.of(
                    arguments("publications", 1L),
                    arguments("infos", 1L),
                    arguments("authors", 1L),
                    arguments("categories", 1L),
                    arguments("publication_categories", 1L),
                    arguments("comments", 1L)
            );
        }

        @ParameterizedTest(name = "после повторной синхронизации в таблице {0} по-прежнему {1} строк (дубликатов нет)")
        @MethodSource("expectedRows")
        void shouldNotCreateDuplicates(String table, long expected) {
            assertThat(countRows(table)).isEqualTo(expected);
        }
    }

    // ---------- 3. Откат транзакции (Rollback) ----------

    @Nested
    @DisplayName("Синхронизация статьи с некорректными данными (title = null)")
    class Rollback {

        @BeforeEach
        void run() {
            // автор и категории успешно вставляются до падения на публикации (title NOT NULL)
            ParsedPublicationDto invalid = dto("broken", null, 100,
                    new ParsedAuthorDto("author", "Автор", new BigDecimal("10.00"), 50),
                    List.of(JAVA, HIBERNATE),
                    List.of(comment(1L)));

            syncService.saveOrUpdateArticles(List.of(invalid));
        }

        @ParameterizedTest(name = "таблица {0} пуста: осиротевших записей нет")
        @ValueSource(strings = {"publications", "infos", "authors", "categories",
                "publication_categories", "comments"})
        void shouldLeaveTableEmpty(String table) {
            assertThat(countRows(table)).isZero();
        }
    }


    private static ParsedPublicationDto dto(String slug, String title, int views, ParsedAuthorDto author,
                                            List<ParsedCategoryDto> categories, List<ParsedCommentDto> comments) {
        return new ParsedPublicationDto(
                title, NOW, 5, views, "Превью " + slug,
                "https://habr.com/img/" + slug + ".png",
                "https://habr.com/ru/articles/" + slug + "/",
                author, categories, comments);
    }

    private static ParsedCommentDto comment(long habrId) {
        return new ParsedCommentDto(habrId, "commenter", NOW, "Комментарий " + habrId);
    }

    private long countRows(String table) {
        return inTransaction(s -> s.createNativeQuery("select count(*) from " + table, Long.class)
                .getSingleResult());
    }

    private <T> T singleValue(String hql, Class<T> type) {
        return inTransaction(s -> s.createQuery(hql, type).getSingleResult());
    }

    private void clearDatabase() {
        inTransaction(s -> {
            // порядок важен из-за внешних ключей
            for (String table : List.of("comments", "infos", "publication_categories",
                    "publications", "categories", "authors")) {
                s.createNativeQuery("delete from " + table).executeUpdate();
            }
            return null;
        });
    }

    private <T> T inTransaction(Function<Session, T> work) {
        Session session = sessionFactory.getCurrentSession();
        Transaction tx = session.beginTransaction();
        try {
            T result = work.apply(session);
            tx.commit();
            return result;
        } catch (RuntimeException e) {
            if (tx.isActive()) {
                tx.rollback();
            }
            throw e;
        }
    }
}