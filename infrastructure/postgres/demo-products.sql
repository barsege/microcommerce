-- Run against a local product_db after product-service creates the products table.
INSERT INTO products (name, description, category, price, stock, reserved_stock, image_url, active, created_at, updated_at)
SELECT sample.name, sample.description, sample.category, sample.price, sample.stock, 0, sample.image_url, TRUE,
       CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM (VALUES
    ('Çakıl Seramik Kupa', 'Benekli sır ve geniş kulplu 320 ml seramik kupa.', 'Ev ve yaşam', 329.90, 18, '/images/demo-products.jpg#kupa'),
    ('Zeytin Bez Çanta', 'Günlük kullanım için kalın pamuklu kumaş ve uzun omuz askısı.', 'Aksesuar', 449.90, 12, '/images/demo-products.jpg#canta'),
    ('Kiremit Defter Seti', 'İki farklı renkte, noktalı sayfalı A5 ciltli defter.', 'Kırtasiye', 379.90, 24, '/images/demo-products.jpg#defter'),
    ('Amber Soya Mumu', 'Amber cam kavanozda sedir ve bergamot kokulu soya mumu.', 'Ev ve yaşam', 519.90, 10, '/images/demo-products.jpg#mum')
) AS sample(name, description, category, price, stock, image_url)
WHERE NOT EXISTS (SELECT 1 FROM products WHERE products.name = sample.name);
