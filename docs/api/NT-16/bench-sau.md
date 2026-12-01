### Tìm ứng viên cho JD seed #1 (SAU – NT-16)

`GET /jobs/a5fa8cbc-ecfb-ceeb-feb5-607d9a4dc190/candidates?page=1&size=20` qua gateway, 10 lần liên tiếp.

| Lần | Thời gian (client) | X-Response-Time | HTTP | Tổng ứng viên | Trên trang | truncated |
|---|---|---|---|---|---|---|
| 1 | 395 ms | 365ms | 200 | 1000 | 20 | false |
| 2 | 451 ms | 427ms | 200 | 1000 | 20 | false |
| 3 | 395 ms | 353ms | 200 | 1000 | 20 | false |
| 4 | 358 ms | 322ms | 200 | 1000 | 20 | false |
| 5 | 480 ms | 392ms | 200 | 1000 | 20 | false |
| 6 | 411 ms | 359ms | 200 | 1000 | 20 | false |
| 7 | 281 ms | 251ms | 200 | 1000 | 20 | false |
| 8 | 308 ms | 284ms | 200 | 1000 | 20 | false |
| 9 | 757 ms | 715ms | 200 | 1000 | 20 | false |
| 10 | 643 ms | 609ms | 200 | 1000 | 20 | false |

**Trung bình 10 lần: 448 ms** · lần đầu 395 ms · trung bình các lần sau 454 ms · p95 757 ms · nhỏ nhất 281 ms · lớn nhất 757 ms

Đạt tiêu chí (< 1 giây trung bình, mọi lần 200): **ĐẠT**

Máy đo: Windows_NT 10.0.26200 · CPU AMD Ryzen 5 5500U with Radeon Graphics × 12 luồng · RAM 7.3 GB · Node v22.23.2 · backend chạy bằng Docker Desktop (scripts/dev-up.ps1).
