-- Problems with vehicles reported by tourists (SCRUM-65, BR28). A report keeps the vehicle its booking's trip had when
-- it was sent, whatever the trip gets later. A booking can have several reports. The company is the vehicle's.
CREATE TABLE problem_report (
    id          UUID PRIMARY KEY,
    vehicle_id  UUID NOT NULL,
    booking_id  UUID NOT NULL,
    description VARCHAR(2000) NOT NULL,
    created_at  TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_problem_report_vehicle FOREIGN KEY (vehicle_id) REFERENCES vehicle (id),
    CONSTRAINT fk_problem_report_booking FOREIGN KEY (booking_id) REFERENCES booking (id)
);

-- The operators read the reports of their company's vehicles, newest first.
CREATE INDEX ix_problem_report_vehicle ON problem_report (vehicle_id, created_at DESC);
CREATE INDEX ix_problem_report_booking ON problem_report (booking_id);
