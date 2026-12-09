-- Sahip olmayan personelde sahiplik cagristiran unvanlari bosalt
UPDATE staff SET title = NULL WHERE role <> 'OWNER' AND title IS NOT NULL AND (lower(title) LIKE '%sahib%' OR lower(title) LIKE '%sahip%' OR lower(title) LIKE '%patron%' OR lower(title) LIKE '%yönetici%' OR lower(title) LIKE '%müdür%');
-- Sahiplerin eski yazimini kanonik yap
UPDATE staff SET title = 'İşletme sahibi' WHERE role = 'OWNER' AND title = 'İşletme Sahibi';
