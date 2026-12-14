-- Dev profile only: application-dev.yaml adds classpath:db/dev to spring.flyway.locations, and Flyway
-- runs this callback after every migrate, i.e. on every start. Prod never sees this folder.
-- It puts the demo back the way the defense script expects it: three crews and five orders, one in
-- each status, MO-2026-0001 IN_PROGRESS (the order the Lab 6 demo completes). Prices follow the
-- default tariff in application.yaml (PriceCalculator). Customers and phones are made up.

-- the demo orders start from nothing: their history, their bookings, then the rows
DELETE FROM move_order_event WHERE move_order_id IN
  (SELECT id FROM move_order WHERE business_key IN
     ('MO-2026-0001', 'MO-2026-0002', 'MO-2026-0003', 'MO-2026-0004', 'MO-2026-0005'));
DELETE FROM crew_booking WHERE move_order_id IN
  (SELECT id FROM move_order WHERE business_key IN
     ('MO-2026-0001', 'MO-2026-0002', 'MO-2026-0003', 'MO-2026-0004', 'MO-2026-0005'));
DELETE FROM move_order WHERE business_key IN
  ('MO-2026-0001', 'MO-2026-0002', 'MO-2026-0003', 'MO-2026-0004', 'MO-2026-0005');

-- another crew under a demo name (made by a test or by a manager) keeps its row under a longer name,
-- so the demo crews below never hit UNIQUE (name) and the start never fails
UPDATE crew SET name = left(name, 28) || ' #' || left(id::text, 8)
 WHERE name IN ('Alatau', 'Kok-Tobe', 'Medeu')
   AND id NOT IN ('c4e00001-2026-4000-8000-000000000001',
                  'c4e00002-2026-4000-8000-000000000002',
                  'c4e00003-2026-4000-8000-000000000003');

INSERT INTO crew (id, name, size, truck, active) VALUES
  ('c4e00001-2026-4000-8000-000000000001', 'Alatau',  3, 'GAZelle Next, 4 m', true),
  ('c4e00002-2026-4000-8000-000000000002', 'Kok-Tobe', 4, 'Isuzu NPR, 6 m',    true),
  ('c4e00003-2026-4000-8000-000000000003', 'Medeu',   2, 'Ford Transit, 3 m', true)
ON CONFLICT (id) DO UPDATE
  SET name = EXCLUDED.name, size = EXCLUDED.size, truck = EXCLUDED.truck, active = true;

INSERT INTO move_order (id, business_key, status, title, deposit_paid,
                        customer_name, customer_phone, from_address, to_address,
                        rooms, distance_km, floor, has_elevator, price_kzt, deposit_kzt, cancel_reason, created_at) VALUES
  ('5eed0001-2026-4000-8000-000000000001', 'MO-2026-0001', 'IN_PROGRESS',
   'Office move: Abay 10 -> Dostyk 5 (dev demo)', true,
   'Aigerim Sadykova', '+7 701 555 0101', 'Abay 10, Almaty', 'Dostyk 5, Almaty',
   3, 6, 4, true, 65400, 13100, NULL, now() - interval '5 days'),
  ('5eed0002-2026-4000-8000-000000000002', 'MO-2026-0002', 'REQUESTED',
   '2-room flat: Tole bi 59 -> Satpayev 30a', false,
   'Daniyar Omarov', '+7 702 555 0102', 'Tole bi 59, Almaty', 'Satpayev 30a, Almaty',
   2, 12, 5, false, 64800, 13000, NULL, now() - interval '1 days'),
  ('5eed0003-2026-4000-8000-000000000003', 'MO-2026-0003', 'SCHEDULED',
   'Studio: Zheltoksan 115 -> Gagarin 238', true,
   'Madina Tulegenova', '+7 705 555 0103', 'Zheltoksan 115, Almaty', 'Gagarin 238, Almaty',
   1, 3, 2, false, 36500, 7300, NULL, now() - interval '3 days'),
  ('5eed0004-2026-4000-8000-000000000004', 'MO-2026-0004', 'COMPLETED',
   '4-room flat: Al-Farabi 77 -> Raiymbek 160', true,
   'Yerlan Abenov', '+7 707 555 0104', 'Al-Farabi 77, Almaty', 'Raiymbek 160, Almaty',
   4, 25, 9, true, 88000, 17600, NULL, now() - interval '10 days'),
  ('5eed0005-2026-4000-8000-000000000005', 'MO-2026-0005', 'CANCELLED',
   '2-room flat: Kabanbay batyr 83 -> Furmanov 50', false,
   'Saule Nurpeisova', '+7 708 555 0105', 'Kabanbay batyr 83, Almaty', 'Furmanov 50, Almaty',
   2, 8, 1, false, 51200, 10300, 'customer moved the date to spring', now() - interval '6 days');

-- a slot a real booking already took stays with it: the demo booking is skipped, the start does not fail
INSERT INTO crew_booking (move_order_id, crew_id, move_date)
SELECT '5eed0001-2026-4000-8000-000000000001', id, current_date FROM crew
 WHERE id = 'c4e00001-2026-4000-8000-000000000001'
ON CONFLICT DO NOTHING;
INSERT INTO crew_booking (move_order_id, crew_id, move_date)
SELECT '5eed0003-2026-4000-8000-000000000003', id, current_date + 2 FROM crew
 WHERE id = 'c4e00002-2026-4000-8000-000000000002'
ON CONFLICT DO NOTHING;
INSERT INTO crew_booking (move_order_id, crew_id, move_date)
SELECT '5eed0004-2026-4000-8000-000000000004', id, current_date - 3 FROM crew
 WHERE id = 'c4e00002-2026-4000-8000-000000000002'
ON CONFLICT DO NOTHING;

INSERT INTO move_order_event (move_order_id, type, status, actor, note, at) VALUES
  ('5eed0001-2026-4000-8000-000000000001', 'CREATED',      'REQUESTED',   'aliya', NULL, now() - interval '5 days'),
  ('5eed0001-2026-4000-8000-000000000001', 'DEPOSIT_PAID', 'REQUESTED',   'aliya', 'deposit 13100 KZT', now() - interval '4 days'),
  ('5eed0001-2026-4000-8000-000000000001', 'SCHEDULED',    'SCHEDULED',   'aliya', 'crew Alatau', now() - interval '4 days'),
  ('5eed0001-2026-4000-8000-000000000001', 'STARTED',      'IN_PROGRESS', 'aliya', NULL, now() - interval '2 hours'),
  ('5eed0002-2026-4000-8000-000000000002', 'CREATED',      'REQUESTED',   'aliya', NULL, now() - interval '1 day'),
  ('5eed0003-2026-4000-8000-000000000003', 'CREATED',      'REQUESTED',   'aliya', NULL, now() - interval '3 days'),
  ('5eed0003-2026-4000-8000-000000000003', 'DEPOSIT_PAID', 'REQUESTED',   'aliya', 'deposit 7300 KZT', now() - interval '3 days'),
  ('5eed0003-2026-4000-8000-000000000003', 'SCHEDULED',    'SCHEDULED',   'aliya', 'crew Kok-Tobe', now() - interval '2 days'),
  ('5eed0004-2026-4000-8000-000000000004', 'CREATED',      'REQUESTED',   'aliya', NULL, now() - interval '10 days'),
  ('5eed0004-2026-4000-8000-000000000004', 'DEPOSIT_PAID', 'REQUESTED',   'aliya', 'deposit 17600 KZT', now() - interval '9 days'),
  ('5eed0004-2026-4000-8000-000000000004', 'SCHEDULED',    'SCHEDULED',   'aliya', 'crew Kok-Tobe', now() - interval '9 days'),
  ('5eed0004-2026-4000-8000-000000000004', 'STARTED',      'IN_PROGRESS', 'aliya', NULL, now() - interval '3 days'),
  ('5eed0004-2026-4000-8000-000000000004', 'COMPLETED',    'COMPLETED',   'nurlan', 'settled with the payment provider', now() - interval '3 days'),
  ('5eed0005-2026-4000-8000-000000000005', 'CREATED',      'REQUESTED',   'aliya', NULL, now() - interval '6 days'),
  ('5eed0005-2026-4000-8000-000000000005', 'CANCELLED',    'CANCELLED',   'nurlan', 'customer moved the date to spring', now() - interval '5 days');
