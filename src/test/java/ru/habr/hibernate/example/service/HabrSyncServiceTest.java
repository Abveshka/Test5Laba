package ru.habr.hibernate.example.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.dto.ParsedPublicationDto.ParsedAuthorDto;
import ru.habr.hibernate.example.dto.ParsedPublicationDto.ParsedCategoryDto;
import ru.habr.hibernate.example.dto.ParsedPublicationDto.ParsedCommentDto;
import ru.habr.hibernate.example.entity.Author;
import ru.habr.hibernate.example.entity.Category;
import ru.habr.hibernate.example.entity.Publication;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HabrSyncServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2025, 1, 15, 10, 30);

    @Mock private TransactionRunner transactionRunner;
    @Mock private AuthorSyncService authorSyncService;
    @Mock private CategorySyncService categorySyncService;
    @Mock private CommentSyncService commentSyncService;
    @Mock private PublicationSyncService publicationSyncService;

    private HabrSyncService service;

    @BeforeEach
    void setUp() {
        // Транзакция просто выполняет переданный код
        lenient().doAnswer(inv -> {
            inv.<Runnable>getArgument(0).run();
            return null;
        }).when(transactionRunner).run(any(Runnable.class));

        service = new HabrSyncService(
                transactionRunner,
                authorSyncService,
                categorySyncService,
                commentSyncService,
                publicationSyncService
        );
    }

    // ---------- пустой список и количество статей ----------

    @Test
    @DisplayName("Пустой список: нет обращений ни к транзакциям, ни к сервисам")
    void saveOrUpdateArticles_withEmptyList_shouldDoNothing() {
        service.saveOrUpdateArticles(List.of());

        verifyNoInteractions(transactionRunner, authorSyncService, categorySyncService,
                commentSyncService, publicationSyncService);
    }

    @ParameterizedTest(name = "{0} статей -> {0} транзакций")
    @ValueSource(ints = {1, 2, 5})
    void saveOrUpdateArticles_shouldRunEachArticleInOwnTransaction(int count) {
        service.saveOrUpdateArticles(articles(count));

        verify(transactionRunner, times(count)).run(any(Runnable.class));
    }

    @ParameterizedTest(name = "{0} статей -> {0} сохранений публикации")
    @ValueSource(ints = {1, 2, 5})
    void saveOrUpdateArticles_shouldSavePublicationForEachArticle(int count) {
        service.saveOrUpdateArticles(articles(count));

        verify(publicationSyncService, times(count)).saveOrUpdate(any(), any(), any());
    }

    // ---------- одна успешно обработанная статья ----------

    @Nested
    @DisplayName("Одна статья обрабатывается успешно")
    class SingleArticle {

        private final ParsedPublicationDto dto = dto(1);
        private final Author author = new Author();
        private final Set<Category> categories = Set.of(new Category());
        private final Publication publication = new Publication();

        @BeforeEach
        void run() {
            when(authorSyncService.findOrCreate(dto.author())).thenReturn(author);
            when(categorySyncService.findOrCreateAll(dto.categories())).thenReturn(categories);
            when(publicationSyncService.saveOrUpdate(dto, author, categories)).thenReturn(publication);

            service.saveOrUpdateArticles(List.of(dto));
        }

        @Test
        @DisplayName("автор ищется/создаётся по данным из DTO")
        void shouldSyncAuthorFromDto() {
            verify(authorSyncService).findOrCreate(dto.author());
        }

        @Test
        @DisplayName("категории ищутся/создаются по данным из DTO")
        void shouldSyncCategoriesFromDto() {
            verify(categorySyncService).findOrCreateAll(dto.categories());
        }

        @Test
        @DisplayName("публикация сохраняется с автором и категориями, которые вернули сервисы")
        void shouldSavePublicationWithResolvedAuthorAndCategories() {
            verify(publicationSyncService).saveOrUpdate(dto, author, categories);
        }

        @Test
        @DisplayName("комментарии сохраняются для публикации, которую вернул publicationSyncService")
        void shouldSyncCommentsForSavedPublication() {
            verify(commentSyncService).findOrCreateAll(dto.comments(), publication);
        }
    }

    // ---------- сбой в одной статье не ломает остальные ----------

    enum FailingStep { AUTHOR, CATEGORIES, PUBLICATION, COMMENTS }

    @Nested
    @DisplayName("Одна из статей падает на разных шагах")
    class ArticleFails {

        private final ParsedPublicationDto broken = dto(1);
        private final ParsedPublicationDto healthy = dto(2);
        private final Publication healthyPublication = new Publication();

        private void stubScenario(FailingStep step) {
            RuntimeException boom = new RuntimeException("boom");
            switch (step) {
                case AUTHOR -> doThrow(boom).when(authorSyncService).findOrCreate(broken.author());
                case CATEGORIES -> doThrow(boom).when(categorySyncService).findOrCreateAll(broken.categories());
                case PUBLICATION -> doThrow(boom).when(publicationSyncService)
                        .saveOrUpdate(eq(broken), any(), any());
                case COMMENTS -> doThrow(boom).when(commentSyncService)
                        .findOrCreateAll(eq(broken.comments()), any());
            }

            Author healthyAuthor = new Author();
            Set<Category> healthyCategories = Set.of(new Category());
            lenient().when(authorSyncService.findOrCreate(healthy.author())).thenReturn(healthyAuthor);
            lenient().when(categorySyncService.findOrCreateAll(healthy.categories())).thenReturn(healthyCategories);
            lenient().when(publicationSyncService.saveOrUpdate(healthy, healthyAuthor, healthyCategories))
                    .thenReturn(healthyPublication);
        }

        @ParameterizedTest(name = "сбой на шаге {0}: исключение не пробрасывается")
        @EnumSource(FailingStep.class)
        void shouldNotThrow(FailingStep step) {
            stubScenario(step);

            assertThatCode(() -> service.saveOrUpdateArticles(List.of(broken, healthy)))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "сбой на шаге {0}: следующая статья обрабатывается")
        @EnumSource(FailingStep.class)
        void shouldContinueWithNextArticle(FailingStep step) {
            stubScenario(step);

            service.saveOrUpdateArticles(List.of(broken, healthy));

            verify(commentSyncService).findOrCreateAll(healthy.comments(), healthyPublication);
        }

        @ParameterizedTest(name = "сбой на шаге {0}: на каждую статью по транзакции")
        @EnumSource(FailingStep.class)
        void shouldTryBothArticles(FailingStep step) {
            stubScenario(step);

            service.saveOrUpdateArticles(List.of(broken, healthy));

            verify(transactionRunner, times(2)).run(any(Runnable.class));
        }

        @Test
        @DisplayName("сбой при сохранении публикации: комментарии «сломанной» статьи не сохраняются")
        void whenPublicationFails_shouldNotSyncCommentsOfBrokenArticle() {
            stubScenario(FailingStep.PUBLICATION);

            service.saveOrUpdateArticles(List.of(broken));

            verify(commentSyncService, never()).findOrCreateAll(eq(broken.comments()), any());
        }
    }

    // ---------- сбой самого TransactionRunner (например, commit) ----------

    @Nested
    @DisplayName("TransactionRunner падает на первой статье")
    class TransactionRunnerFails {

        private final ParsedPublicationDto first = dto(1);
        private final ParsedPublicationDto second = dto(2);

        @BeforeEach
        void run() {
            // перебиваем стаб из setUp: первый вызов падает, второй выполняет Runnable
            doThrow(new RuntimeException("commit failed"))
                    .doAnswer(inv -> {
                        inv.<Runnable>getArgument(0).run();
                        return null;
                    })
                    .when(transactionRunner).run(any(Runnable.class));
        }

        @Test
        @DisplayName("исключение не пробрасывается")
        void shouldNotThrow() {
            assertThatCode(() -> service.saveOrUpdateArticles(List.of(first, second)))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("вторая статья всё равно обрабатывается")
        void shouldProcessSecondArticle() {
            service.saveOrUpdateArticles(List.of(first, second));

            verify(authorSyncService).findOrCreate(second.author());
        }

        @Test
        @DisplayName("тело первой транзакции не выполнялось")
        void shouldNotExecuteFirstArticleBody() {
            service.saveOrUpdateArticles(List.of(first, second));

            verify(authorSyncService, never()).findOrCreate(first.author());
        }
    }

    @Nested
    @DisplayName("Ошибка внутри транзакции должна дойти до TransactionRunner (иначе не будет rollback)")
    class ErrorReachesTransactionRunner {

        private final ParsedPublicationDto dto = dto(1);
        private Runnable transactionBody;

        @BeforeEach
        void captureBody() {
            doAnswer(inv -> {
                transactionBody = inv.getArgument(0);
                return null;
            }).when(transactionRunner).run(any(Runnable.class));

            service.saveOrUpdateArticles(List.of(dto));
        }

        @ParameterizedTest(name = "сбой на шаге {0}: тело транзакции бросает исключение")
        @EnumSource(FailingStep.class)
        void shouldPropagateException(FailingStep step) {
            RuntimeException boom = new RuntimeException("boom");
            switch (step) {
                case AUTHOR -> doThrow(boom).when(authorSyncService).findOrCreate(dto.author());
                case CATEGORIES -> doThrow(boom).when(categorySyncService).findOrCreateAll(dto.categories());
                case PUBLICATION -> doThrow(boom).when(publicationSyncService).saveOrUpdate(eq(dto), any(), any());
                case COMMENTS -> doThrow(boom).when(commentSyncService).findOrCreateAll(eq(dto.comments()), any());
            }

            assertThatThrownBy(() -> transactionBody.run()).isSameAs(boom);
        }
    }


    private static List<ParsedPublicationDto> articles(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(HabrSyncServiceTest::dto).toList();
    }

    private static ParsedPublicationDto dto(int n) {
        return new ParsedPublicationDto(
                "Статья " + n,
                NOW,
                5,
                100,
                "Превью " + n,
                "https://habr.com/img/" + n + ".png",
                "https://habr.com/ru/articles/" + n + "/",
                new ParsedAuthorDto("author-" + n, "Имя " + n, new BigDecimal("10.00"), 50),
                List.of(new ParsedCategoryDto("cat-" + n, "Категория " + n)),
                List.of(new ParsedCommentDto(100L + n, "commenter", NOW, "Комментарий " + n))
        );
    }
}