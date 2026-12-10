package ru.district.testing.delivery.application;

import ru.district.testing.delivery.domain.AnswerValidation;
import ru.district.testing.delivery.domain.RejectionReason;
import ru.district.testing.delivery.domain.SessionReader;
import ru.district.testing.delivery.domain.SessionWriter;
import ru.district.testing.delivery.domain.Submission;
import ru.district.testing.delivery.domain.SubmissionRejectedException;
import ru.district.testing.delivery.domain.SubmissionRepository;
import ru.district.testing.delivery.domain.TestDefinition;
import ru.district.testing.delivery.domain.TestDefinitionRepository;
import ru.district.testing.delivery.domain.TestSession;
import java.time.Clock;
import java.util.function.Supplier;

/** UC-01 [FR-01]: отправка теста на проверку. Только оркестрация: правила живут в TestSession. */
public final class SubmissionService {
    private final SessionReader sessionReader;
    private final SessionWriter sessionWriter;
    private final TestDefinitionRepository definitions;
    private final SubmissionRepository submissions;
    private final SubmissionEventPublisher events;
    private final AnswerValidation validation;
    private final Clock clock;
    private final Supplier<String> ids;

    public SubmissionService(SessionReader sessionReader, SessionWriter sessionWriter,
                             TestDefinitionRepository definitions, SubmissionRepository submissions,
                             SubmissionEventPublisher events, AnswerValidation validation,
                             Clock clock, Supplier<String> ids) {
        this.sessionReader = sessionReader;
        this.sessionWriter = sessionWriter;
        this.definitions = definitions;
        this.submissions = submissions;
        this.events = events;
        this.validation = validation;
        this.clock = clock;
        this.ids = ids;
    }

    public SubmissionReceipt submit(SubmitTestCommand command) {
        TestSession session = sessionReader.findSession(command.sessionId()).orElseThrow(() ->
                new SubmissionRejectedException(RejectionReason.SESSION_NOT_FOUND,
                        "Сессия " + command.sessionId() + " не найдена"));
        TestDefinition definition = definitions.findById(session.testId()).orElseThrow(() ->
                new IllegalStateException("Нет определения теста " + session.testId()));

        Submission submission = session.submit(command.answers(), definition, validation,
                clock.instant(), ids.get());

        submissions.save(submission);
        sessionWriter.save(session);
        events.publish(TestSubmittedEvent.from(submission));
        return SubmissionReceipt.of(submission, definition.questionCount());
    }
}
