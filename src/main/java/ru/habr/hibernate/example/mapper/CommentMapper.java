package ru.habr.hibernate.example.mapper;

import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.entity.Comment;

public class CommentMapper {
    public Comment toEntity(ParsedPublicationDto.ParsedCommentDto dto) {
        Comment comment = new Comment();
        comment.setHabrId(dto.habrId());
        comment.setAuthorNickname(dto.nickname());
        comment.setPublishedAt(dto.publishedAt());
        comment.setText(dto.text());
        return comment;
    }

    public void update(Comment comment, ParsedPublicationDto.ParsedCommentDto dto) {
        comment.setAuthorNickname(dto.nickname());
        comment.setPublishedAt(dto.publishedAt());
        comment.setText(dto.text());
    }
}