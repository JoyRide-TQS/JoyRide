-- Which operator has read which problem report (SCRUM-65): the navbar counts the ones each operator has left to read.
-- A report with no row is unread. Goes with the report or the operator it is about.
CREATE TABLE problem_report_read (
    report_id   UUID NOT NULL,
    operator_id UUID NOT NULL,
    PRIMARY KEY (report_id, operator_id),
    CONSTRAINT fk_problem_report_read_report
        FOREIGN KEY (report_id) REFERENCES problem_report (id) ON DELETE CASCADE,
    CONSTRAINT fk_problem_report_read_operator
        FOREIGN KEY (operator_id) REFERENCES operator (user_id) ON DELETE CASCADE
);

-- What an operator has read.
CREATE INDEX ix_problem_report_read_operator ON problem_report_read (operator_id);
