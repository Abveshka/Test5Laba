package ru.habr.hibernate.example.mapper;

import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.entity.Author;
import ru.habr.hibernate.example.entity.Category;
import ru.habr.hibernate.example.entity.Info;
import ru.habr.hibernate.example.entity.Publication;

import java.util.Set;

public class PublicationMapper {

    public Publication toEntity(ParsedPublicationDto dto, Author author, Set<Category> categories) {
        Publication publication = new Publication();
        fillFields(publication, dto);

        Info info = new Info();
        info.setImageUrl(dto.imageUrl());
        info.setFullTextUrl(dto.fullTextUrl());
        publication.setInfo(info);

        author.addPublication(publication);
        categories.forEach(publication::addCategory);
        return publication;
    }

    public void update(Publication publication, ParsedPublicationDto dto,
                       Author author, Set<Category> categories) {
        fillFields(publication, dto);

        if (publication.getInfo() != null) {
            publication.getInfo().setImageUrl(dto.imageUrl());
            publication.getInfo().setFullTextUrl(dto.fullTextUrl());
        }

        publication.setAuthor(author);
        publication.getCategories().clear();
        categories.forEach(publication::addCategory);
    }

    private void fillFields(Publication publication, ParsedPublicationDto dto) {
        publication.setTitle(dto.title());
        publication.setPublishedAt(dto.publishedAt());
        publication.setReadingTime(dto.readingTime());
        publication.setViewsCount(dto.viewsCount());
        publication.setPreviewText(dto.previewText());
    }
}
