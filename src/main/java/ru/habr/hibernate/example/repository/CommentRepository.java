package ru.habr.hibernate.example.repository;

import org.hibernate.SessionFactory;
import ru.habr.hibernate.example.entity.Comment;
import java.util.Optional;
import java.util.List;

public class CommentRepository extends BaseRepository<Comment, Long>{
    public CommentRepository(SessionFactory sessionFactory) {
        super(sessionFactory, Comment.class);
    }

    public Optional<Comment> findByHabrId(Long habrId) {
        return getSession().createQuery(
                        "FROM Comment c WHERE c.habrId = :habrId",
                        Comment.class)
                .setParameter("habrId", habrId)
                .uniqueResultOptional();
    }

    public List<Comment> findByPublicationId(Long publicationId) {
        return getSession().createQuery(
                        "FROM Comment c WHERE c.publication.id = :publicationId",
                        Comment.class)
                .setParameter("publicationId", publicationId)
                .getResultList();
    }

    public List<Comment> findByAuthorNickname(String authorNickname) {
        return getSession().createQuery(
                        "FROM Comment c WHERE c.authorNickname = :nickname",
                        Comment.class)
                .setParameter("nickname", authorNickname)
                .getResultList();
    }
}