# Microservices E-Commerce Application

Spring Boot + React ile geliştirilmiş mikroservis tabanlı e-ticaret uygulaması. Proje; ürün listeleme, sepet yönetimi, sipariş oluşturma, RabbitMQ ile event-driven Saga akışı, Keycloak JWT authentication ve Iyzico sandbox ödeme entegrasyonunu içerir.

## Proje Özellikleri

- Product listing ve product detail ekranları
- Cart management: ürün ekleme, adet güncelleme, ürün çıkarma, sepet temizleme
- Order creation ve kullanıcıya ait siparişleri listeleme
- RabbitMQ ile event-driven Saga flow
- Stok reserve, confirm ve rollback akışı
- PaymentProvider abstraction
- MockPaymentProvider ve IyzicoPaymentProvider
- Teslimat adresi ve iyzico Checkout Form entegrasyonu
- Keycloak tabanlı JWT authentication
- API Gateway seviyesinde role-based authorization
- Cart ve Order kullanıcı izolasyonu için JWT `sub` kullanımı
- React frontend içinde Keycloak login/logout/register/forgot password akışı
- Swagger/OpenAPI dokümantasyonu
- Unit ve controller testleri
- Jib ile Docker image build konfigürasyonu

## Mimari

| Servis | Port | Görev |
| --- | ---: | --- |
| discovery-server | 8761 | Eureka service discovery sağlar. Mikroservisler bu registry üzerinden birbirini bulur. |
| config-server | 8888 | Native profile ile çalışan Spring Cloud Config Server yapısıdır. |
| api-gateway | 8080 | Spring Cloud Gateway WebFlux ile backend servislerini tek giriş noktasından expose eder. JWT doğrulama ve role-based access burada yapılır. |
| product-service | 8081 | Ürün listeleme, ürün detayı, ürün oluşturma ve stok reserve/confirm/rollback işlemlerini yönetir. |
| cart-service | 8082 | Authenticated kullanıcının sepet işlemlerini yönetir. Kullanıcı kimliği JWT subject üzerinden alınır. |
| order-service | 8083 | Sipariş oluşturur, sipariş durumlarını yönetir ve OrderCreatedEvent yayınlar. Kullanıcı siparişleri JWT subject ile izole edilir. |
| payment-service | 8084 | StockReservedEvent sonrası ödeme işlemini çalıştırır ve ödeme sonucuna göre PaymentCompletedEvent veya PaymentFailedEvent yayınlar. |

## Sipariş fiyatı

Sipariş servisi ürün adı ve fiyatını ürün servisinden toplu olarak alır (`POST /internal/products/prices`). Yerel adres `http://localhost:8081` olup `PRODUCT_SERVICE_URL` ile değiştirilebilir. İki servisi birlikte güncelleyin.

`POST /api/orders` isteğindeki `unitPrice` müşterinin gördüğü fiyattır. Fiyat değişmişse servis siparişi kaydetmeden `409 PRICE_CHANGED` ile güncel kalemleri ve toplamı döner. Müşteri onayladığında fiyatlar yeniden kontrol edilir. Ürün servisine ulaşılamazsa `503` döner.

## Ödeme sonrası sepet

Sipariş oluşturulunca sepet korunur. `cart-service`, RabbitMQ üzerindeki `cart.payment-completed.queue` kuyruğundan başarılı ödeme bildirimini alır. Aynı veritabanı işleminde sipariş numarasını `cart_applied_payments` tablosuna kaydeder ve yalnızca satın alınan adetleri düşer. Tekrar gelen bildirimler sepeti değiştirmez. Stok veya ödeme hatasında sepet korunur.

Arayüzün gönderdiği `cartItemId` alanı sipariş, ürün ve ödeme servislerinden geçer. Bu sayede müşteri ödeme beklerken ürünü çıkarıp yeniden eklerse yeni satır korunur. Eski istemciler bu alanı göndermezse yalnızca kullanıcı ve ürün numarasıyla eşleştirme yapılır. Servisleri ve arayüzü birlikte güncelleyin. İlk ödeme öncesi sepet servisinin RabbitMQ kuyruğunu oluşturduğundan emin olun.

## Order / Payment Saga Flow

Projede kullanılan ana event isimleri:

- `OrderCreatedEvent`
- `StockReservedEvent`
- `StockReservationFailedEvent`
- `PaymentCompletedEvent`
- `PaymentFailedEvent`

Akış:

1. Kullanıcı ürünleri listeler ve sepete ürün ekler.
2. Kullanıcı sepetten sipariş oluşturur.
3. `order-service`, siparişi `CREATED` durumunda kaydeder ve `OrderCreatedEvent` yayınlar.
4. `product-service` aynı ürüne ait adetleri toplar ve ürünleri kimlik sırasıyla kilitler. Tüm stoklar yeterliyse tek işlemde ayırır. Stok yetmezse hiçbir ürünü ayırmadan `StockReservationFailedEvent` gönderir. Sipariş `STOCK_RESERVATION_FAILED` durumuna geçer ve `stockFailureReason` alanı siparişler ekranında gösterilir. Bu durumda ödeme başlamaz.
5. Stok reserve başarılıysa `StockReservedEvent` yayınlanır.
6. `payment-service`, `StockReservedEvent` dinler ve seçili payment provider ile ödeme işlemini başlatır.
7. Ödeme başarılıysa `PaymentCompletedEvent` yayınlanır.
8. `order-service`, siparişi `PAID` durumuna alır; `product-service` reserved stock için confirm işlemi yapar.
9. Ödeme başarısızsa `PaymentFailedEvent` yayınlanır.
10. `order-service`, siparişi `PAYMENT_FAILED` durumuna alır; `product-service` reserved stock için rollback/release işlemi yapar.

### Tekrarlanan stok bildirimleri

Ürün servisi her siparişin stok durumunu `order_stock` tablosunda stok değişikliğiyle aynı işlemde kaydeder. Aynı sipariş bildirimi yeniden gelirse stok ikinci kez ayrılmaz. İlk kesin ödeme sonucu stoğu düşürür veya ayırmayı kaldırır. Sonraki bildirimler bu sonucu değiştirmez. Ödeme beklenirken stok ayırma bildirimi gerekirse yeniden gönderilebilir.

Güncelleme öncesinde ayrılmış ve ödemesi beklenen siparişler sonuçlanabilir. Önceki sürümde stok işlemi tamamlanmış siparişlerin geçmiş bildirimleri için bu tablo geriye dönük kayıt içermez. Eski mesajları topluca yeniden göndermeden önce ilgili siparişlerin stok durumunu doğrulayın.

## Authentication & Authorization

Keycloak konfigürasyonu kodda şu değerlerle kullanılıyor:

- Keycloak URL: `http://localhost:8089`
- Realm: `microcommerce`
- Client: `microcommerce-frontend`
- JWT issuer-uri: `http://localhost:8089/realms/microcommerce`
- JWK set URI: `http://localhost:8089/realms/microcommerce/protocol/openid-connect/certs`

API Gateway JWT Resource Server olarak çalışır. Keycloak access token içindeki `realm_access.roles` alanından roller okunur ve Spring Security authority formatına çevrilir.

Mevcut authorization kuralları:

- Public: `GET /api/products/**`
- USER: `/api/carts/**`, `/api/orders/**`
- ADMIN: `POST /api/products` ve `PATCH /api/products/{id}`. Ürün servisi de bu isteklerin JWT ve rolünü doğrular.

### Ürün yönetimi

Keycloak'ta `microcommerce` realm'inde kullanıcıya `ADMIN` rolünü ver. Kullanıcı yeniden giriş yaptığında **Yönetim** bağlantısından ürün ekleyebilir ve mevcut ürünlerin fiyatını veya toplam stoğunu değiştirebilir.

Güncelleme isteğinde yalnızca değişen alanları gönder. Fiyat için `{"price":149.90}`, stok için `{"stock":12,"expectedStock":10}` gönderilebilir. `expectedStock` ekranda son görülen toplam adettir. Bu değer değişmişse veya istenen toplam adet bekleyen siparişlere ayrılan adetten düşükse API `409 Conflict` döner.

Cart ve Order servislerinde veri sahipliği frontend'den gelen `userId` ile yapılmaz. Authenticated JWT içindeki `sub` değeri alınır ve `userId` olarak saklanır. Böylece `user1` sadece kendi cart/order kayıtlarını, `user2` sadece kendi kayıtlarını görür.

Frontend tarafında `keycloak-js` kullanılır. Login, logout, register, forgot password ve account management işlemleri Keycloak'a redirect edilerek yapılır. `/token` route'u manuel token debug/fallback amacıyla korunmuştur.

## Payment Integration

### Aynı sipariş için tek tahsilat

Ödeme servisi önce PostgreSQL üzerinde sipariş numarasıyla bir `PENDING` kaydı açar. Yalnızca bu kaydı ilk açan işlem ödeme isteği gönderir. Aynı siparişe ait sonraki mesajlar, varsa bekleyen sonuç bildirimini yeniden gönderebilir. Yeni tahsilat başlatamaz. Bu kural reddedilmiş siparişler için de geçerlidir.

Ödeme formu açıldığında servis iyzico oturumunu siparişe bağlar. Aynı sipariş için tekrar gelen istekler mevcut bağlantıyı kullanır. Doğrulanamayan ödeme sonuçları `UNKNOWN` olarak saklanır. Mağaza yetkilisi sağlayıcı kaydını kontrol etmeden aynı sipariş için yeni ödeme başlatmamalıdır.

**Mevcut veritabanına geçiş** için eski ödeme servisi örneklerini durdurduktan sonra `payment_db` üzerinde aşağıdaki sorguyla mükerrer veya sipariş numarasız kayıtları kontrol edin.

```sql
SELECT order_id, COUNT(*) FROM payments
GROUP BY order_id HAVING COUNT(*) > 1 OR order_id IS NULL;
```

Sonuç varsa kayıtları otomatik silmeyin. Sağlayıcı kayıtlarıyla karşılaştırıp geçmişi koruyarak düzeltin. Yeni tablo için Hibernate benzersizlik kuralını oluşturur. Mevcut tabloda `payments.order_id` üzerinde tek sütunlu benzersiz kısıt yoksa servisleri başlatmadan önce ekleyin.

```sql
ALTER TABLE payments ALTER COLUMN order_id SET NOT NULL;
ALTER TABLE payments ADD CONSTRAINT uq_payments_order_id UNIQUE (order_id);
```

Eşzamanlılık testi için yalnızca ayrı bir test PostgreSQL veritabanını gösteren `PAYMENT_TEST_URL` (JDBC adresi), `PAYMENT_TEST_USER` ve `PAYMENT_TEST_PASSWORD` ortam değişkenleriyle ödeme servisinde Maven testlerini çalıştırın. Test tablo oluşturabilir ve örnek ödeme kaydı bırakır. Adres verilmezse bu test atlanır.

### Teslimat ve iyzico Checkout Form

Sepetten **Teslimat ve ödeme** ekranına geçilir. Türkiye içi teslimat ve aynı adrese fatura desteklenir. `POST /api/orders` artık `items` ile birlikte zorunlu bir `delivery` nesnesi alır.

```json
{
  "delivery": {
    "firstName": "Ada", "lastName": "Test", "email": "ada@example.org",
    "phone": "5000000000", "city": "Ankara", "district": "Çankaya",
    "postalCode": "06000", "street": "Örnek Mahallesi Test Sokak No 1"
  },
  "items": [
    {"productId": 1, "cartItemId": 1, "productName": "Defter", "unitPrice": 85, "quantity": 2}
  ]
}
```

Ödeme servisi için ortam değişkenlerini uygulamayı başlatmadan önce ayarlayın. Anahtarları Git'e veya React ortamına eklemeyin.

| Değişken | Kullanım |
| --- | --- |
| `PAYMENT_PROVIDER` | Varsayılan `iyzico`. Sadece yerel deneme için `mock` otomatik test ödemesi yapar. |
| `IYZICO_API_KEY`, `IYZICO_SECRET_KEY` | iyzico sandbox hesabının anahtarları |
| `IYZICO_BASE_URL` | Varsayılan `https://sandbox-api.iyzipay.com` |
| `IYZICO_CALLBACK_URL` | Dışarıdan erişilen HTTPS adresi. Örneğin `https://odeme.example.org/iyzico/callback` adresine gelen POST isteğini doğrudan ödeme servisinin 8084 portundaki `/iyzico/callback` yoluna yönlendirin. Yalnızca bu yolu dışarı açın. |
| `CHECKOUT_RETURN_URL` | Tarayıcının ödeme sonrası döneceği mağaza adresi. Yerelde `http://localhost:5173/cart` |
| `ORDER_SERVICE_URL` | Ödeme servisinin sipariş bilgilerini aldığı adres. Yerelde `http://localhost:8083` |

Yapılandırma eksikse ödeme düğmesi devre dışıdır. Stok ayrılınca arayüz `POST /api/payments/{id}/checkout` ile oturum ister. Sipariş sahibinin erişim belirteciyle adres ve tutarlar sunucudan okunur. T.C. kimlik numarası sadece iyzico formunu başlatmak için gönderilir. Kart bilgileri iyzico sayfasına girilir. [Form başlatma](https://docs.iyzico.com/en/payment-methods/checkoutform/cf-implementation/cf-initialize) ve [sonuç sorgulama](https://docs.iyzico.com/en/payment-methods/checkoutform/cf-implementation/cf-retrieve) belgeleri entegrasyon alanlarını açıklar.

Başlatılmayan ödeme 15 dakika sonra iptal edilir. Açılmış formun süresi dolduğunda sonuç iyzico'dan sorgulanır. İmza, sipariş, para birimi, tutar veya ödeme durumu doğrulanamazsa stok otomatik bırakılmaz. İlk iki saat içinde beş dakika aralıklarla yeniden kontrol edilir. Sonuç hâlâ belirsizse sağlayıcı kayıtlarıyla karşılaştırın.

## Tech Stack

Backend:

- Java 17
- Spring Boot 3.5.x
- Spring Cloud Gateway WebFlux
- Spring Cloud Netflix Eureka
- Spring Cloud Config
- Spring Data JPA
- PostgreSQL
- RabbitMQ
- Keycloak JWT Resource Server
- Iyzico Java SDK
- Swagger/OpenAPI
- JUnit, Mockito, Spring Security Test

Frontend:

- React
- Vite
- React Router
- Fetch tabanlı merkezi `apiClient`
- `keycloak-js`

DevOps:

- Docker Compose
- Jib Maven Plugin

## Running the Project

### Infrastructure Başlatma

```powershell
cd infrastructure
docker compose up -d
```

Bu komut PostgreSQL, RabbitMQ ve Keycloak servislerini başlatır.

Servis URL'leri:

- RabbitMQ Management: `http://localhost:15672`
- Keycloak: `http://localhost:8089`
- Keycloak admin kullanıcı bilgisi docker compose içinde `admin/admin` olarak tanımlıdır.

Keycloak kurulumu için realm, client, role ve kullanıcı ayarlarını yapmak gerekir. Detaylı adımlar için:

```text
docs/keycloak-setup.md
```

### Backend Servisleri Başlatma Sırası

Önerilen sıra:

1. discovery-server
2. config-server
3. product-service
4. cart-service
5. order-service
6. payment-service
7. api-gateway

Örnek:

```powershell
cd backend\discovery-server
.\mvnw.cmd spring-boot:run
```

```powershell
cd backend\config-server
.\mvnw.cmd spring-boot:run
```

```powershell
cd backend\payment-service
set IYZICO_API_KEY=your_sandbox_api_key
set IYZICO_SECRET_KEY=your_sandbox_secret_key
.\mvnw.cmd spring-boot:run
```

Diğer servisler için de aynı komut kendi klasörlerinde çalıştırılır:

```powershell
.\mvnw.cmd spring-boot:run
```

### Frontend Başlatma

```powershell
cd frontend\ecommerce-ui
npm install
npm run dev
```

Frontend varsayılan olarak:

```text
http://localhost:5173
```

API Gateway base URL:

```text
http://localhost:8080
```

### Yerel örnek katalog

Ürün servisi tabloları oluşturduktan sonra, proje kök dizininden aşağıdaki komutları çalıştırarak varsayılan yerel Docker veritabanına dört örnek ürün ekleyebilirsin. Komutlar aynı isimdeki ürünleri tekrar eklemez.

```powershell
docker cp infrastructure/postgres/demo-products.sql microcommerce-postgres:/tmp/demo-products.sql
docker exec microcommerce-postgres psql -U postgres -d product_db -v ON_ERROR_STOP=1 -f /tmp/demo-products.sql
```

## Swagger URLs

Her servis kendi Swagger UI endpointine sahiptir:

- Product Service: `http://localhost:8081/swagger-ui.html`
- Cart Service: `http://localhost:8082/swagger-ui.html`
- Order Service: `http://localhost:8083/swagger-ui.html`
- Payment Service: `http://localhost:8084/swagger-ui.html`

## API Endpoint Özeti

API Gateway üzerinden kullanılan ana endpointler:

```text
GET    /api/products
GET    /api/products/{id}
POST   /api/products

POST   /api/carts/items
GET    /api/carts
GET    /api/carts/payments/{orderId}/applied
PUT    /api/carts/items/{productId}
DELETE /api/carts/items/{productId}
DELETE /api/carts

POST   /api/orders
GET    /api/orders
GET    /api/orders/{orderId}
```

Cart ve Order endpointleri authenticated user için çalışır; request path veya body üzerinden `userId` gönderilmez.

## Test

Her backend servisinde testleri çalıştırmak için:

```powershell
cd backend\product-service
.\mvnw.cmd test
```

```powershell
cd backend\cart-service
.\mvnw.cmd test
```

```powershell
cd backend\order-service
.\mvnw.cmd test
```

```powershell
cd backend\payment-service
.\mvnw.cmd test
```

Frontend build kontrolü:

```powershell
cd frontend\ecommerce-ui
npm run build
```

## Jib

Backend servislerinde Jib Maven Plugin konfigürasyonu bulunur. Dockerfile yazmadan image oluşturmak için servis klasöründe:

```powershell
.\mvnw.cmd jib:dockerBuild
```

Tar çıktısı almak için:

```powershell
.\mvnw.cmd jib:buildTar
```

Image isimleri `microcommerce/*` formatındadır. Örnekler:

- `microcommerce/discovery-server`
- `microcommerce/config-server`
- `microcommerce/api-gateway`
- `microcommerce/product-service`
- `microcommerce/cart-service`
- `microcommerce/order-service`
- `microcommerce/payment-service`

Not: `jib:dockerBuild` local Docker daemon'a erişim gerektirir. Docker Desktop kapalıysa veya daemon erişimi yoksa build hata verebilir.

## Demo Flow

1. Infrastructure servislerini başlat.
2. Keycloak'ta `microcommerce` realm, `microcommerce-frontend` client ve `USER`/`ADMIN` rollerini hazırla.
3. Frontend'i aç: `http://localhost:5173`
4. Register veya Login ile Keycloak üzerinden giriş yap.
5. Product list ekranından ürünleri görüntüle.
6. Product detail ekranından ürünü sepete ekle.
7. Sepetten teslimat ekranını aç, adresi gir ve toplamı onayla.
8. Stok ayrılınca açılan iyzico formunda test kartıyla ödemeyi tamamla.
9. Iyzico sandbox success durumunda order `PAID` olur ve stok confirm edilir.
10. Payment failure durumunda order `PAYMENT_FAILED` olur ve stok rollback/release edilir.
11. Orders ekranında authenticated kullanıcının siparişleri görüntülenir.

## Known Notes / Limitations

- Iyzico sandbox ortamında gerçek kart kullanılmaz; sandbox test kartı kullanılır.
- Production ortamı için secret management gerekir. API key ve secret key repository içine yazılmamalıdır.
- Jib local Docker daemon build işlemi geliştirme ortamına bağlıdır.
- Eski numeric veya hardcoded user test dataları varsa user isolation testinden önce cart/order/payment tabloları temizlenmelidir.

## Future Improvements

- AWS deployment
- CI/CD pipeline geliştirme
- Monitoring ve Slack notification
- Production secret management entegrasyonu

## Final Project Summary

Bu proje Spring Boot mikroservisleri ve React frontend ile geliştirilmiş uçtan uca bir e-ticaret MVP'sidir. API Gateway, Eureka, PostgreSQL, RabbitMQ, Keycloak ve Iyzico sandbox entegrasyonlarıyla gerçekçi bir mikroservis mimarisi sunar. Sipariş ve ödeme akışı RabbitMQ eventleri üzerinden Saga yaklaşımıyla ilerler. Frontend tarafında Keycloak login akışı, role-based UI ve authenticated user'a ait cart/order izolasyonu desteklenir.
