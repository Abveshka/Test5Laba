package ru.habr.hibernate.example.scheduler;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ru.habr.hibernate.example.HabrSyncTask;
import ru.habr.hibernate.example.SyncScheduler;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.parser.HabrParser;
import ru.habr.hibernate.example.service.HabrSyncService;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SyncSchedulerTest {

    private static final long INTERVAL_MS = 50;
    private static final int TIMEOUT_MS = 2000;

    private SyncScheduler scheduler;

    @AfterEach
    void tearDown() {
        if (scheduler != null) scheduler.stop();
    }

    @Test
    @DisplayName("Периодичность: задача запускается повторно через заданный интервал")
    void shouldRunTaskRepeatedly() {
        HabrParser parser = mock(HabrParser.class);
        HabrSyncService syncService = mock(HabrSyncService.class);
        when(parser.parseArticles()).thenReturn(List.of());

        scheduler = new SyncScheduler(new HabrSyncTask(parser, syncService),
                INTERVAL_MS, TimeUnit.MILLISECONDS);
        scheduler.start();

        verify(parser, timeout(TIMEOUT_MS).atLeast(3)).parseArticles(); //atLeast(3) - перезапуск
    }

    @Test
    @DisplayName("Живучесть: после падения парсера в первом цикле работа продолжается")
    void shouldSurviveParserFailure() {
        HabrParser parser = mock(HabrParser.class);
        HabrSyncService syncService = mock(HabrSyncService.class);
        when(parser.parseArticles())
                .thenThrow(new RuntimeException("парсер упал"))
                .thenReturn(List.of());

        scheduler = new SyncScheduler(new HabrSyncTask(parser, syncService),
                INTERVAL_MS, TimeUnit.MILLISECONDS);
        scheduler.start();

        verify(parser, timeout(TIMEOUT_MS).atLeast(3)).parseArticles();
    }

    @Test
    @DisplayName("Живучесть: после падения БД в первом цикле работа продолжается")
    void shouldSurviveDatabaseFailure() {
        HabrParser parser = mock(HabrParser.class);
        HabrSyncService syncService = mock(HabrSyncService.class);
        when(parser.parseArticles()).thenReturn(List.of(mock(ParsedPublicationDto.class)));
        doThrow(new RuntimeException("БД недоступна"))
                .doNothing()
                .when(syncService).saveOrUpdateArticles(any());

        scheduler = new SyncScheduler(new HabrSyncTask(parser, syncService),
                INTERVAL_MS, TimeUnit.MILLISECONDS);
        scheduler.start();

        verify(syncService, timeout(TIMEOUT_MS).atLeast(3)).saveOrUpdateArticles(any());
    }

    @Test
    @DisplayName("Живучесть: планировщик переживает исключение, вылетевшее из самой задачи")
    void shouldSurviveTaskFailure() {
        Runnable task = mock(Runnable.class);
        doThrow(new RuntimeException("сбой")).doNothing().when(task).run();

        scheduler = new SyncScheduler(task, INTERVAL_MS, TimeUnit.MILLISECONDS);
        scheduler.start();

        verify(task, timeout(TIMEOUT_MS).atLeast(3)).run();
    }
}