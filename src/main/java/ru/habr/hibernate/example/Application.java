package ru.habr.hibernate.example;

import lombok.extern.slf4j.Slf4j;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import ru.habr.hibernate.example.mapper.AuthorMapper;
import ru.habr.hibernate.example.mapper.CategoryMapper;
import ru.habr.hibernate.example.mapper.CommentMapper;
import ru.habr.hibernate.example.mapper.PublicationMapper;
import ru.habr.hibernate.example.parser.HabrParser;
import ru.habr.hibernate.example.parser.JsoupHabrParser;
import ru.habr.hibernate.example.repository.AuthorRepository;
import ru.habr.hibernate.example.repository.CategoryRepository;
import ru.habr.hibernate.example.repository.CommentRepository;
import ru.habr.hibernate.example.repository.PublicationRepository;
import ru.habr.hibernate.example.service.*;

import java.sql.SQLException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Slf4j
public class Application {
    private static final int SYNC_INTERVAL_MINUTES = 5;
    private static final int SHUTDOWN_TIMEOUT_SECONDS = 10;

    private SessionFactory sessionFactory;
    private ScheduledExecutorService scheduler;

    public void start() {
        sessionFactory = createSessionFactory();

        HabrSyncService syncService = createSyncService(sessionFactory);
        HabrParser parser = new JsoupHabrParser();

        scheduler = Executors.newSingleThreadScheduledExecutor();
        scheduler.scheduleWithFixedDelay(
                new HabrSyncTask(parser, syncService),
                0, SYNC_INTERVAL_MINUTES, TimeUnit.MINUTES);
        log.info("Задача синхронизации запущена, интервал: {} мин.", SYNC_INTERVAL_MINUTES);

        Runtime.getRuntime().addShutdownHook(new Thread(this::stop));
    }

    public void stop() {
        log.info("Остановка приложения, закрытие соединений...");
        stopScheduler();
        if (sessionFactory != null && !sessionFactory.isClosed()) {
            sessionFactory.close();
        }
        log.info("Ресурсы успешно освобождены.");
    }


    private SessionFactory createSessionFactory() {
        log.info("Создание SessionFactory...");
        SessionFactory factory = new Configuration().configure().buildSessionFactory();
        log.info("SessionFactory создана, подключение к БД установлено.");
        return factory;
    }

    private HabrSyncService createSyncService(SessionFactory factory) {
        return new HabrSyncService(
                new TransactionRunner(factory),
                new AuthorSyncService(new AuthorRepository(factory), new AuthorMapper()),
                new CategorySyncService(new CategoryRepository(factory), new CategoryMapper()),
                new CommentSyncService(new CommentRepository(factory), new CommentMapper()),
                new PublicationSyncService(new PublicationRepository(factory), new PublicationMapper()));
    }

    private void stopScheduler() {
        if (scheduler == null) return;
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                log.warn("Задача не завершилась за {} сек., принудительная остановка.", SHUTDOWN_TIMEOUT_SECONDS);
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
