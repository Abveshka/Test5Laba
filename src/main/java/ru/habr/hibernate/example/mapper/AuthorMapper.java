package ru.habr.hibernate.example.mapper;

import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.entity.Author;

public class AuthorMapper {

    public Author toEntity(ParsedPublicationDto.ParsedAuthorDto dto) {
        Author author = new Author();
        author.setNickname(dto.nickname());
        author.setName(dto.name());
        author.setRating(dto.rating());
        author.setFollowersCount(dto.followersCount());
        return author;
    }

    public void update(Author author, ParsedPublicationDto.ParsedAuthorDto dto) {
        author.setName(dto.name());
        author.setRating(dto.rating());
        author.setFollowersCount(dto.followersCount());
    }
}
