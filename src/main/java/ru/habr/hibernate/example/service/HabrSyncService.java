package ru.habr.hibernate.example.service;

import lombok.extern.slf4j.Slf4j;
import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.entity.Author;
import ru.habr.hibernate.example.entity.Category;
import ru.habr.hibernate.example.entity.Comment;
import ru.habr.hibernate.example.entity.Publication;

import java.util.List;
import java.util.Set;

@Slf4j
public class HabrSyncService {
    private final TransactionRunner transactionRunner;
    private final AuthorSyncService authorSyncService;
    private final CategorySyncService categorySyncService;
    private final CommentSyncService commentSyncService;
    private final PublicationSyncService publicationSyncService;

    public HabrSyncService(TransactionRunner transactionRunner,
                           AuthorSyncService authorSyncService,
                           CategorySyncService categorySyncService,
                           CommentSyncService commentSyncService,
                           PublicationSyncService publicationSyncService) {
        this.transactionRunner = transactionRunner;
        this.authorSyncService = authorSyncService;
        this.categorySyncService = categorySyncService;
        this.commentSyncService = commentSyncService;
        this.publicationSyncService = publicationSyncService;
    }

    public void saveOrUpdateArticles(List<ParsedPublicationDto> dtos) {
        for (ParsedPublicationDto dto : dtos) {
            try {
                transactionRunner.run(() -> syncArticle(dto));
            } catch (Exception e) {
                log.error("Ошибка при синхронизации статьи [{}]", dto.fullTextUrl(), e);
            }
        }
    }

    private void syncArticle(ParsedPublicationDto dto) {
        Author author = authorSyncService.findOrCreate(dto.author());
        Set<Category> categories = categorySyncService.findOrCreateAll(dto.categories());
        Publication publication = publicationSyncService.saveOrUpdate(dto, author, categories);

        log.info("Комментариев к сохранению для '{}': {}", dto.title(), dto.comments().size());
        commentSyncService.findOrCreateAll(dto.comments(), publication);
    }
}