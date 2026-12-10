package ru.habr.hibernate.example.service;

import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.entity.Author;
import ru.habr.hibernate.example.mapper.AuthorMapper;
import ru.habr.hibernate.example.repository.AuthorRepository;

public class AuthorSyncService {
    private final AuthorRepository authorRepository;
    private final AuthorMapper mapper;

    public AuthorSyncService(AuthorRepository authorRepository, AuthorMapper mapper) {
        this.authorRepository = authorRepository;
        this.mapper = mapper;
    }

    public Author findOrCreate(ParsedPublicationDto.ParsedAuthorDto dto) {
        return authorRepository.findByNickname(dto.nickname())
                .map(existing -> {
                    mapper.update(existing, dto);
                    return existing;
                })
                .orElseGet(() -> authorRepository.save(mapper.toEntity(dto)));
    }
}
