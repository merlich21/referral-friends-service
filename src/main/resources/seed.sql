-- Необязательные демонстрационные пользователи. Выполняйте только на пустой БД.
INSERT INTO users(id, login, referral_code) VALUES
  (1, 'user1', 'DEMO0001'),
  (2, 'user2', 'DEMO0002'),
  (3, 'user3', 'DEMO0003'),
  (4, 'user4', 'DEMO0004'),
  (5, 'user5', 'DEMO0005');

-- Синхронизируем sequence identity после явной вставки ID.
SELECT setval(pg_get_serial_sequence('users', 'id'), (SELECT MAX(id) FROM users));
