-- ===========================================================
-- Seed data: default rooms + default test user
-- Runs after Hibernate creates schema (spring.jpa.defer-datasource-initialization=true)
-- Guarded with WHERE NOT EXISTS so it is safe to run on every restart.
-- ===========================================================

-- Default test user: username=testuser, password=password (BCrypt hashed)
INSERT INTO users (username, password_hash, created_at, is_online)
SELECT 'testuser', '$2b$10$0ka3445SyDpihxfT/xjqeeOJfuzn2Qb1eV9o6ztq3vEbToxzL0qBW', NOW(), FALSE
WHERE NOT EXISTS (SELECT 1 FROM users WHERE username = 'testuser');

-- Default rooms, per Document 5 section 5.3
INSERT INTO rooms (name, description, is_active, created_at)
SELECT 'General', 'General discussion for everyone', TRUE, NOW()
WHERE NOT EXISTS (SELECT 1 FROM rooms WHERE name = 'General');

INSERT INTO rooms (name, description, is_active, created_at)
SELECT 'Tech-Talk', 'Technology and programming discussions', TRUE, NOW()
WHERE NOT EXISTS (SELECT 1 FROM rooms WHERE name = 'Tech-Talk');

INSERT INTO rooms (name, description, is_active, created_at)
SELECT 'Random', 'Random conversations and fun', TRUE, NOW()
WHERE NOT EXISTS (SELECT 1 FROM rooms WHERE name = 'Random');
