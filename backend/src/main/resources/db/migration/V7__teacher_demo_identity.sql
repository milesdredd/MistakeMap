ALTER TABLE app_user
    ADD COLUMN role VARCHAR(20) NOT NULL DEFAULT 'STUDENT';

ALTER TABLE app_user
    ADD CONSTRAINT app_user_role_check
    CHECK (role IN ('STUDENT', 'TEACHER'));

INSERT INTO app_user (username, display_name, role) VALUES
('demo_teacher', 'Demo Teacher', 'TEACHER');
