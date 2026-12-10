package ru.habr.hibernate.example;

import lombok.extern.slf4j.Slf4j;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.parser.HabrParser;
import ru.habr.hibernate.example.service.HabrSyncService;

import java.util.List;

@Slf4j
public class HabrSyncTask implements Runnable {
    private final HabrParser parser;
    private final HabrSyncService syncService;

    public HabrSyncTask(HabrParser parser, HabrSyncService syncService) {
        this.parser = parser;
        this.syncService = syncService;
    }

    @Override
    public void run() {
        log.info("Начало синхронизации (парсер: {})", parser.getClass().getSimpleName());
        try {
            List<ParsedPublicationDto> articles = parser.parseArticles();
            if (articles.isEmpty()) {
                log.info("Новых данных не получено.");
                return;
            }
            syncService.saveOrUpdateArticles(articles);
            log.info("Синхронизация завершена. Обработано статей: {}", articles.size());
        } catch (Exception e) {
            log.error("Ошибка во время выполнения задачи по расписанию: {}", e.getMessage(), e);
        }
    }
}
