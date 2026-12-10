package ru.habr.hibernate.example.service;

import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.entity.Author;
import ru.habr.hibernate.example.entity.Category;
import ru.habr.hibernate.example.entity.Publication;
import ru.habr.hibernate.example.mapper.PublicationMapper;
import ru.habr.hibernate.example.repository.PublicationRepository;

import java.util.Set;

public class PublicationSyncService {
    private final PublicationRepository publicationRepository;
    private final PublicationMapper mapper;

    public PublicationSyncService(PublicationRepository publicationRepository, PublicationMapper mapper) {
        this.publicationRepository = publicationRepository;
        this.mapper = mapper;
    }

    public Publication saveOrUpdate(ParsedPublicationDto dto, Author author, Set<Category> categories) {
        return publicationRepository.findByFullTextUrl(dto.fullTextUrl())
                .map(existing -> {
                    mapper.update(existing, dto, author, categories);
                    return existing;
                })
                .orElseGet(() ->
                        publicationRepository.save(mapper.toEntity(dto, author, categories)));
    }
}
