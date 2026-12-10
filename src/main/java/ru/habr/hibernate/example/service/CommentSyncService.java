package ru.habr.hibernate.example.service;

import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.entity.Comment;
import ru.habr.hibernate.example.entity.Publication;
import ru.habr.hibernate.example.mapper.CommentMapper;
import ru.habr.hibernate.example.repository.CommentRepository;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class CommentSyncService {
    private final CommentRepository commentRepository;
    private final CommentMapper mapper;

    public CommentSyncService(CommentRepository commentRepository, CommentMapper mapper) {
        this.commentRepository = commentRepository;
        this.mapper = mapper;
    }

    public Set<Comment> findOrCreateAll(
            List<ParsedPublicationDto.ParsedCommentDto> dtos,
            Publication publication) {

        Set<Comment> result = new HashSet<>();

        for (ParsedPublicationDto.ParsedCommentDto dto : dtos) {
            result.add(findOrCreate(dto, publication));
        }

        return result;
    }

    private Comment findOrCreate(
            ParsedPublicationDto.ParsedCommentDto dto,
            Publication publication) {

        return commentRepository.findByHabrId(dto.habrId())
                .map(existing -> {
                    mapper.update(existing, dto);
                    return existing;
                })
                .orElseGet(() -> {
                    Comment comment = mapper.toEntity(dto);
                    comment.setPublication(publication);
                    return commentRepository.save(comment);
                });
    }
}
