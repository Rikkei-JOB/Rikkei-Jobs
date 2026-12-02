### Tìm ứng viên cho JD seed #1 (SAU – NT-16)

`GET /jobs/a5fa8cbc-ecfb-ceeb-feb5-607d9a4dc190/candidates?page=1&size=20` qua gateway, 10 lần liên tiếp.

| Lần | Thời gian (client) | X-Response-Time | HTTP | Tổng ứng viên | Trên trang | truncated |
|---|---|---|---|---|---|---|
| 1 | 505 ms | 464ms | 200 | 1000 | 20 | false |
| 2 | 475 ms | 448ms | 200 | 1000 | 20 | false |
| 3 | 423 ms | 383ms | 200 | 1000 | 20 | false |
| 4 | 388 ms | 359ms | 200 | 1000 | 20 | false |
| 5 | 647 ms | 617ms | 200 | 1000 | 20 | false |
| 6 | 444 ms | 416ms | 200 | 1000 | 20 | false |
| 7 | 283 ms | 256ms | 200 | 1000 | 20 | false |
| 8 | 292 ms | 264ms | 200 | 1000 | 20 | false |
| 9 | 258 ms | 227ms | 200 | 1000 | 20 | false |
| 10 | 288 ms | 252ms | 200 | 1000 | 20 | false |

**Trung bình 10 lần: 400 ms** · lần đầu 505 ms · trung bình các lần sau 389 ms · p95 647 ms · nhỏ nhất 258 ms · lớn nhất 647 ms

Đạt tiêu chí (< 1 giây trung bình, mọi lần 200): **ĐẠT**

Máy đo: Windows_NT 10.0.26200 · CPU AMD Ryzen 5 5500U with Radeon Graphics × 12 luồng · RAM 7.3 GB · Node v22.23.2 · backend chạy bằng Docker Desktop (scripts/dev-up.ps1).
