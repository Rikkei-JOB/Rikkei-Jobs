-- Mở rộng danh mục kỹ năng IT: bổ sung 26 kỹ năng mới (Backend, Frontend, Database,
-- DevOps, Foundations, Mobile) để trang tìm ứng viên có đủ nhóm kỹ năng công nghệ.
-- Quy ước CHỈ THÊM: không UPDATE/DELETE dòng skills nào đã có. Câu INSERT dùng
-- WHERE NOT EXISTS kiểm cả code lẫn id nên chạy lại nhiều lần vẫn an toàn (idempotent),
-- kể cả khi DB dev đã được admin thêm tay một mã trùng. Cột active lấy mặc định TRUE.
-- Cú pháp theo mẫu V2__skill_catalog.sql, chạy được trên cả PostgreSQL và H2 (MODE=PostgreSQL).
INSERT INTO skills (id, code, name, skill_group)
SELECT CAST(seed.id AS UUID), seed.code, seed.name, seed.skill_group
FROM (VALUES
    ('00000000-0000-0000-0001-000000000021', 'PYTHON', 'Python', 'Backend'),
    ('00000000-0000-0000-0001-000000000022', 'NODEJS', 'Node.js', 'Backend'),
    ('00000000-0000-0000-0001-000000000023', 'CSHARP_DOTNET', 'C#/.NET', 'Backend'),
    ('00000000-0000-0000-0001-000000000024', 'PHP', 'PHP', 'Backend'),
    ('00000000-0000-0000-0001-000000000025', 'GO', 'Go', 'Backend'),
    ('00000000-0000-0000-0001-000000000026', 'HIBERNATE_JPA', 'Hibernate/JPA', 'Backend'),
    ('00000000-0000-0000-0001-000000000027', 'MICROSERVICES', 'Microservices', 'Backend'),
    ('00000000-0000-0000-0001-000000000028', 'GRAPHQL', 'GraphQL', 'Backend'),
    ('00000000-0000-0000-0001-000000000029', 'TYPESCRIPT', 'TypeScript', 'Frontend'),
    ('00000000-0000-0000-0001-000000000030', 'NEXTJS', 'Next.js', 'Frontend'),
    ('00000000-0000-0000-0001-000000000031', 'VUEJS', 'Vue.js', 'Frontend'),
    ('00000000-0000-0000-0001-000000000032', 'ANGULAR', 'Angular', 'Frontend'),
    ('00000000-0000-0000-0001-000000000033', 'TAILWIND_CSS', 'Tailwind CSS', 'Frontend'),
    ('00000000-0000-0000-0001-000000000034', 'REDUX', 'Redux', 'Frontend'),
    ('00000000-0000-0000-0001-000000000035', 'POSTGRESQL', 'PostgreSQL', 'Database'),
    ('00000000-0000-0000-0001-000000000036', 'MYSQL', 'MySQL', 'Database'),
    ('00000000-0000-0000-0001-000000000037', 'MONGODB', 'MongoDB', 'Database'),
    ('00000000-0000-0000-0001-000000000038', 'REDIS', 'Redis', 'Database'),
    ('00000000-0000-0000-0001-000000000039', 'CI_CD', 'CI/CD', 'DevOps'),
    ('00000000-0000-0000-0001-000000000040', 'KUBERNETES', 'Kubernetes', 'DevOps'),
    ('00000000-0000-0000-0001-000000000041', 'AWS', 'AWS', 'DevOps'),
    ('00000000-0000-0000-0001-000000000042', 'NGINX', 'Nginx', 'DevOps'),
    ('00000000-0000-0000-0001-000000000043', 'JENKINS', 'Jenkins', 'DevOps'),
    ('00000000-0000-0000-0001-000000000044', 'DESIGN_PATTERNS', 'Design Patterns', 'Foundations'),
    ('00000000-0000-0000-0001-000000000045', 'PROBLEM_SOLVING', 'Giải quyết vấn đề', 'Foundations'),
    ('00000000-0000-0000-0001-000000000046', 'KOTLIN_ANDROID', 'Kotlin/Android', 'Mobile')
) AS seed(id, code, name, skill_group)
WHERE NOT EXISTS (SELECT 1 FROM skills existing
    WHERE existing.code = seed.code OR existing.id = CAST(seed.id AS UUID));
