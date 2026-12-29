package ru.habr.hibernate.example.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.dto.ParsedPublicationDto.ParsedAuthorDto;
import ru.habr.hibernate.example.entity.Author;
import ru.habr.hibernate.example.entity.Category;
import ru.habr.hibernate.example.entity.Info;
import ru.habr.hibernate.example.entity.Publication;
import ru.habr.hibernate.example.mapper.PublicationMapper;
import ru.habr.hibernate.example.repository.PublicationRepository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PublicationSyncServiceTest {

    private static final Long EXISTING_ID = 42L;
    private static final Long EXISTING_INFO_ID = 7L;

    private static final ParsedPublicationDto DTO = new ParsedPublicationDto(
            "Новый заголовок",
            LocalDateTime.of(2025, 2, 20, 12, 0),
            15,
            9999,
            "Новое превью",
            "https://habr.com/img/new.png",
            "https://habr.com/ru/articles/new/",
            new ParsedAuthorDto("tester", "Тестер", new BigDecimal("12.50"), 100),
            List.of(),
            List.of()
    );

    @Mock private PublicationRepository publicationRepository;
    @Spy private PublicationMapper mapper = new PublicationMapper();

    private PublicationSyncService service;

    private final Author author = author();
    private final Set<Category> categories = new HashSet<>(Set.of(category("java"), category("hibernate")));

    @BeforeEach
    void setUp() {
        service = new PublicationSyncService(publicationRepository, mapper);
    }

    // ---------- публикации ещё нет в БД ----------

    @Nested
    @DisplayName("Публикации с таким fullTextUrl ещё нет в БД")
    class NewPublication {

        private final Publication saved = new Publication();
        private Publication result;

        @BeforeEach
        void run() {
            when(publicationRepository.findByFullTextUrl(DTO.fullTextUrl())).thenReturn(Optional.empty());
            when(publicationRepository.save(any(Publication.class))).thenReturn(saved);

            result = service.saveOrUpdate(DTO, author, categories);
        }

        @Test
        @DisplayName("новая сущность строится через маппер")
        void shouldCreateEntityViaMapper() {
            verify(mapper).toEntity(DTO, author, categories);
        }

        @Test
        @DisplayName("сущность сохраняется в репозиторий один раз")
        void shouldSaveOnce() {
            verify(publicationRepository, times(1)).save(any(Publication.class));
        }

        @Test
        @DisplayName("update не вызывается")
        void shouldNotCallUpdate() {
            verify(mapper, never()).update(any(), any(), any(), any());
        }

        @Test
        @DisplayName("возвращается то, что вернул репозиторий")
        void shouldReturnSavedEntity() {
            assertThat(result).isSameAs(saved);
        }
    }

    // ---------- публикация уже есть в БД ----------

    @Nested
    @DisplayName("Публикация с таким fullTextUrl уже есть в БД")
    class ExistingPublication {

        private Publication existing;
        private Publication result;

        @BeforeEach
        void run() {
            Info info = new Info();
            info.setId(EXISTING_INFO_ID);

            existing = new Publication();
            existing.setId(EXISTING_ID);
            existing.setTitle("Старый заголовок");
            existing.setInfo(info);

            when(publicationRepository.findByFullTextUrl(DTO.fullTextUrl())).thenReturn(Optional.of(existing));

            result = service.saveOrUpdate(DTO, author, categories);
        }

        @Test
        @DisplayName("дубликат не создаётся: save не вызывается")
        void shouldNotSave() {
            verify(publicationRepository, never()).save(any());
        }

        @Test
        @DisplayName("toEntity не вызывается")
        void shouldNotCreateNewEntity() {
            verify(mapper, never()).toEntity(any(), any(), any());
        }

        @Test
        @DisplayName("найденный объект обновляется через маппер")
        void shouldUpdateExistingViaMapper() {
            verify(mapper).update(existing, DTO, author, categories);
        }

        @Test
        @DisplayName("возвращается тот же самый объект")
        void shouldReturnSameInstance() {
            assertThat(result).isSameAs(existing);
        }

        @Test
        @DisplayName("id публикации не потерян")
        void shouldKeepPublicationId() {
            assertThat(result.getId()).isEqualTo(EXISTING_ID);
        }

        @Test
        @DisplayName("id Info не потерян")
        void shouldKeepInfoId() {
            assertThat(result.getInfo().getId()).isEqualTo(EXISTING_INFO_ID);
        }

        static Stream<Arguments> updatedFields() {
            return Stream.of(
                    arguments("title", (Function<Publication, Object>) Publication::getTitle, DTO.title()),
                    arguments("publishedAt", (Function<Publication, Object>) Publication::getPublishedAt, DTO.publishedAt()),
                    arguments("readingTime", (Function<Publication, Object>) Publication::getReadingTime, DTO.readingTime()),
                    arguments("viewsCount", (Function<Publication, Object>) Publication::getViewsCount, DTO.viewsCount()),
                    arguments("previewText", (Function<Publication, Object>) Publication::getPreviewText, DTO.previewText())
            );
        }

        @ParameterizedTest(name = "поле {0} обновлено")
        @MethodSource("updatedFields")
        void shouldUpdateField(String name, Function<Publication, Object> getter, Object expected) {
            assertThat(getter.apply(result)).isEqualTo(expected);
        }
    }


    private static Author author() {
        Author a = new Author();
        a.setNickname("tester");
        a.setName("Тестер");
        return a;
    }

    private static Category category(String slug) {
        Category c = new Category();
        c.setSlug(slug);
        c.setTitle(slug);
        return c;
    }
}
