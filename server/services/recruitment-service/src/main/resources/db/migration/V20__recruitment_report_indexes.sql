CREATE INDEX ix_applications_report_created ON applications (created_at);
CREATE INDEX ix_application_history_report_transitions ON application_status_history (created_at, application_id)
    WHERE to_status IN ('INTERVIEW', 'OFFER', 'HIRED');
