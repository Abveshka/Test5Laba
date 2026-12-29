package ru.habr.hibernate.example.service;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransactionRunnerTest {

    @Mock private SessionFactory sessionFactory;
    @Mock private Session session;
    @Mock private Transaction transaction;

    private TransactionRunner runner;

    @BeforeEach
    void setUp() {
        when(sessionFactory.getCurrentSession()).thenReturn(session);
        when(session.beginTransaction()).thenReturn(transaction);

        runner = new TransactionRunner(sessionFactory);
    }

    static Stream<RuntimeException> exceptions() {
        return Stream.of(
                new IllegalStateException("db error"),
                new IllegalArgumentException("bad data"),
                new UnsupportedOperationException("nope")
        );
    }

    // ---------- действие выполнилось успешно ----------

    @Nested
    @DisplayName("Действие выполнено без ошибок")
    class Success {

        private final List<String> events = new ArrayList<>();

        @BeforeEach
        void run() {
            doAnswer(inv -> events.add("commit")).when(transaction).commit();

            runner.run(() -> events.add("action"));
        }

        @Test
        @DisplayName("транзакция фиксируется после выполнения действия")
        void shouldCommitAfterAction() {
            assertThat(events).containsExactly("action", "commit");
        }

        @Test
        @DisplayName("rollback не вызывается")
        void shouldNotRollback() {
            verify(transaction, never()).rollback();
        }
    }

    // ---------- действие упало ----------

    @Nested
    @DisplayName("Действие бросает исключение, транзакция активна")
    class ActionFails {

        private Throwable runFailing(RuntimeException ex) {
            when(transaction.isActive()).thenReturn(true);
            return catchThrowable(() -> runner.run(() -> { throw ex; }));
        }

        @ParameterizedTest(name = "{0}: транзакция откатывается")
        @MethodSource("ru.habr.hibernate.example.service.TransactionRunnerTest#exceptions")
        void shouldRollback(RuntimeException ex) {
            runFailing(ex);

            verify(transaction).rollback();
        }

        @ParameterizedTest(name = "{0}: commit не вызывается, неполные данные не фиксируются")
        @MethodSource("ru.habr.hibernate.example.service.TransactionRunnerTest#exceptions")
        void shouldNotCommit(RuntimeException ex) {
            runFailing(ex);

            verify(transaction, never()).commit();
        }

        @ParameterizedTest(name = "{0}: то же самое исключение пробрасывается наружу")
        @MethodSource("ru.habr.hibernate.example.service.TransactionRunnerTest#exceptions")
        void shouldRethrowSameException(RuntimeException ex) {
            assertThat(runFailing(ex)).isSameAs(ex);
        }
    }

    // ---------- сам commit упал ----------

    @Nested
    @DisplayName("Исключение бросает сам commit")
    class CommitFails {

        private final RuntimeException commitError = new IllegalStateException("commit failed");

        @BeforeEach
        void stub() {
            doThrow(commitError).when(transaction).commit();
            when(transaction.isActive()).thenReturn(true);
        }

        @Test
        @DisplayName("транзакция откатывается")
        void shouldRollback() {
            catchThrowable(() -> runner.run(() -> { }));

            verify(transaction).rollback();
        }

        @Test
        @DisplayName("исключение commit пробрасывается наружу")
        void shouldRethrow() {
            assertThat(catchThrowable(() -> runner.run(() -> { }))).isSameAs(commitError);
        }
    }
}