package ru.habr.hibernate.example.service;

import org.hibernate.SessionFactory;
import org.hibernate.Transaction;

public class TransactionRunner {
    private final SessionFactory sessionFactory;

    public TransactionRunner(SessionFactory sessionFactory) {
        this.sessionFactory = sessionFactory;
    }

    public void run(Runnable action) {
        Transaction transaction = sessionFactory.getCurrentSession().beginTransaction();
        try {
            action.run();
            transaction.commit();
        } catch (Exception e) {
            if (transaction.isActive()) {
                transaction.rollback();
            }
            throw e;
        }
    }
}