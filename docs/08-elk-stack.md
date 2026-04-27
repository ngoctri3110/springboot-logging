# Chương 8: ELK Stack - Tập trung hóa Log

## Mục lục
- [1. ELK Stack Overview](#1-elk-stack-overview)
- [2. Kiến trúc tổng quan](#2-kiến-trúc-tổng-quan)
- [3. Setup với Docker Compose](#3-setup-với-docker-compose)
- [4. Hướng dẫn Step-by-Step](#4-hướng-dẫn-step-by-step)
- [5. Logstash Pipeline chi tiết](#5-logstash-pipeline-chi-tiết)
- [6. Kibana Features](#6-kibana-features)
- [7. Index Lifecycle Management](#7-index-lifecycle-management)
- [8. Troubleshooting](#8-troubleshooting)
- [9. Tips & Tricks](#9-tips--tricks)

---

## 1. ELK Stack Overview

**ELK Stack** là bộ ba công cụ open-source phổ biến nhất để **centralized logging**:

| Component | Vai trò | Mô tả |
|-----------|---------|--------|
| **E**lasticsearch | Storage + Search | Full-text search engine, lưu trữ và index logs |
| **L**ogstash | Ingestion + Transform | Thu thập, parse, transform, và forward logs |
| **K**ibana | Visualization | UI để search, visualize, và tạo dashboard |

### Tại sao cần ELK?

- **Tập trung hóa**: Tất cả logs từ mọi service ở một nơi
- **Tìm kiếm nhanh**: Full-text search trên hàng TB dữ liệu
- **Tương quan**: Kết nối logs qua traceId across services
- **Visualization**: Dashboard real-time cho monitoring
- **Alerting**: Tự động alert khi phát hiện patterns bất thường

---

## 2. Kiến trúc tổng quan

```
┌─────────────────────────────────────────────────────────┐
│                    APPLICATIONS                         │
│                                                         │
│  ┌──────────┐  ┌──────────┐  ┌──────────┐              │
│  │ Order    │  │ User     │  │ Payment  │              │
│  │ Service  │  │ Service  │  │ Service  │   ...        │
│  │ (JSON)   │  │ (JSON)   │  │ (JSON)   │              │
│  └────┬─────┘  └────┬─────┘  └────┬─────┘              │
│       │              │              │                    │
│       │    TCP :5000  │              │                    │
│       └──────────────┼──────────────┘                    │
│                      │                                   │
└──────────────────────┼───────────────────────────────────┘
                       │
                 ┌─────▼─────┐
                 │           │
                 │ LOGSTASH  │  ← Parse, filter, enrich
                 │ :5000     │
                 │           │
                 └─────┬─────┘
                       │
                 ┌─────▼─────┐
                 │           │
                 │ELASTIC    │  ← Index, store, search
                 │SEARCH     │
                 │ :9200     │
                 │           │
                 └─────┬─────┘
                       │
                 ┌─────▼─────┐
                 │           │
                 │  KIBANA   │  ← Visualize, dashboard
                 │  :5601    │
                 │           │
                 └───────────┘
```

---

## 3. Setup với Docker Compose

Project đã có sẵn file [`docker-compose.yml`](../docker-compose.yml) với đầy đủ các services.

### Services trong Docker Compose

```yaml
services:
  # 1. Elasticsearch - Lưu trữ và tìm kiếm logs
  elasticsearch:
    image: docker.elastic.co/elasticsearch/elasticsearch:8.12.0
    ports:
      - "9200:9200"
    environment:
      - discovery.type=single-node           # Chạy single node cho dev
      - xpack.security.enabled=false         # Tắt security cho dev
      - ES_JAVA_OPTS=-Xms512m -Xmx512m      # Giới hạn RAM

  # 2. Logstash - Thu thập và transform logs
  logstash:
    image: docker.elastic.co/logstash/logstash:8.12.0
    ports:
      - "5000:5000"    # TCP input cho Spring Boot
      - "5044:5044"    # Beats input (optional)
    volumes:
      - ./logstash/pipeline:/usr/share/logstash/pipeline    # Pipeline config
      - ./logstash/config/logstash.yml:/usr/share/logstash/config/logstash.yml

  # 3. Kibana - Visualization UI
  kibana:
    image: docker.elastic.co/kibana/kibana:8.12.0
    ports:
      - "5601:5601"
    depends_on:
      - elasticsearch
```

> 📁 Xem file đầy đủ: [`docker-compose.yml`](../docker-compose.yml)

---

## 4. Hướng dẫn Step-by-Step

### Step 1: Khởi động ELK Stack

```bash
# Khởi động tất cả services
docker-compose up -d

# Hoặc chỉ khởi động ELK
docker-compose up -d elasticsearch logstash kibana
```

Kiểm tra trạng thái:
```bash
docker-compose ps
```

Expected output:
```
NAME                STATUS              PORTS
elasticsearch       Up (healthy)        0.0.0.0:9200->9200/tcp
logstash            Up                  0.0.0.0:5000->5000/tcp
kibana              Up (healthy)        0.0.0.0:5601->5601/tcp
```

> **⏱️ Lưu ý**: ELK cần 1-2 phút để khởi động hoàn toàn. Đợi cho đến khi health check pass.

### Step 2: Verify Elasticsearch

```bash
curl http://localhost:9200
```

Expected response:
```json
{
  "name": "elasticsearch",
  "cluster_name": "docker-cluster",
  "cluster_uuid": "...",
  "version": {
    "number": "8.12.0",
    "build_type": "docker"
  },
  "tagline": "You Know, for Search"
}
```

Kiểm tra cluster health:
```bash
curl http://localhost:9200/_cluster/health?pretty
```

### Step 3: Cấu hình Logstash Pipeline

Xem file [`logstash/pipeline/logstash.conf`](../logstash/pipeline/logstash.conf):

```conf
input {
  tcp {
    port => 5000
    codec => json_lines    # Parse JSON từ Spring Boot
  }
}

filter {
  # Parse timestamp
  date {
    match => ["@timestamp", "ISO8601"]
    target => "@timestamp"
  }

  # Thêm fields cho dễ filter
  if [traceId] {
    mutate {
      add_field => { "has_trace" => "true" }
    }
  }

  # Extract log level
  if [level] {
    mutate {
      uppercase => ["level"]
    }
  }
}

output {
  elasticsearch {
    hosts => ["http://elasticsearch:9200"]
    index => "springboot-logs-%{+YYYY.MM.dd}"    # Index theo ngày
  }
}
```

### Step 4: Cấu hình Spring Boot gửi log tới Logstash

Trong [`logback-spring.xml`](../src/main/resources/logback-spring.xml), profile `docker`:

```xml
<springProfile name="docker">
    <appender name="LOGSTASH" 
              class="net.logstash.logback.appender.LogstashTcpSocketAppender">
        <destination>logstash:5000</destination>
        <encoder class="net.logstash.logback.encoder.LogstashEncoder">
            <customFields>{"service":"springboot-logging-demo"}</customFields>
        </encoder>
    </appender>

    <root level="INFO">
        <appender-ref ref="CONSOLE" />
        <appender-ref ref="LOGSTASH" />
    </root>
</springProfile>
```

### Step 5: Chạy App và Generate Logs

```bash
# Chạy Spring Boot app với docker profile
docker-compose up -d app

# Hoặc chạy local
mvn spring-boot:run -Dspring-boot.run.profiles=docker

# Generate logs bằng test script
# Windows:
scripts\test-apis.bat

# Linux/Mac:
bash scripts/test-apis.sh
```

Các API calls mẫu:
```bash
# Tạo order
curl -X POST http://localhost:8080/api/orders \
  -H "Content-Type: application/json" \
  -d '{"productName":"Laptop","quantity":1,"price":999.99}'

# Lấy danh sách orders
curl http://localhost:8080/api/orders

# Lấy order theo ID
curl http://localhost:8080/api/orders/1

# Endpoint chậm (1-3 giây)
curl http://localhost:8080/api/orders/slow

# Trigger error
curl http://localhost:8080/api/orders/999
```

### Step 6: Mở Kibana và tạo Data View

1. Mở browser: **http://localhost:5601**
2. Đợi Kibana load xong (có thể mất 1-2 phút)
3. Vào **Menu** → **Stack Management** → **Data Views**
4. Click **Create data view**
5. Nhập:
   - **Name**: `Spring Boot Logs`
   - **Index pattern**: `springboot-logs-*`
   - **Timestamp field**: `@timestamp`
6. Click **Save data view to Kibana**

### Step 7: Discover - Search và Filter Logs

1. Vào **Menu** → **Discover**
2. Chọn data view **Spring Boot Logs**
3. Bạn sẽ thấy log events hiển thị theo timeline

#### Các cách search:

```
# Tìm theo log level
level: "ERROR"

# Tìm theo traceId
traceId: "64f8e8b2a1c3d4e5"

# Tìm theo service
service: "springboot-logging-demo"

# Tìm theo message
message: "Order created"

# Kết hợp nhiều điều kiện
level: "ERROR" AND service: "springboot-logging-demo"

# Tìm trong khoảng thời gian
@timestamp >= "2024-01-15" AND @timestamp < "2024-01-16"
```

#### Thêm columns hữu ích:
- Click **+** bên cạnh field name trong sidebar
- Thêm: `level`, `message`, `traceId`, `logger_name`, `thread_name`

### Step 8: Tạo Visualization

1. Vào **Menu** → **Visualize Library** → **Create visualization**

#### Bar Chart: Errors theo thời gian
- Type: **Lens** → **Bar vertical**
- X-axis: `@timestamp` (Date histogram)
- Y-axis: Count
- Filter: `level: "ERROR"`
- Break down by: `service`

#### Pie Chart: Phân bố Log Level
- Type: **Lens** → **Pie**
- Slice by: `level.keyword`
- Size by: Count

#### Metric: Tổng số Errors
- Type: **Lens** → **Metric**
- Filter: `level: "ERROR"`
- Primary metric: Count

### Step 9: Tạo Dashboard

1. Vào **Menu** → **Dashboard** → **Create dashboard**
2. Click **Add from library** và thêm các visualizations vừa tạo
3. Sắp xếp layout
4. **Save** dashboard

Dashboard gợi ý:
```
┌─────────────────────────────────────────────────┐
│  Spring Boot Logging Dashboard                   │
├────────────┬────────────┬───────────────────────┤
│ Total Logs │ Total      │ Error Rate            │
│   15,234   │ Errors: 42 │  0.28%               │
├────────────┴────────────┴───────────────────────┤
│                                                  │
│  [═══ Errors over Time (Bar Chart) ═══════════] │
│                                                  │
├─────────────────────┬────────────────────────────┤
│  Log Level          │  Top Error Messages        │
│  Distribution       │                            │
│  (Pie Chart)        │  1. Connection timeout     │
│                     │  2. Order not found         │
│                     │  3. Validation failed       │
└─────────────────────┴────────────────────────────┘
```

---

## 5. Logstash Pipeline chi tiết

### Input Section

```conf
input {
  # TCP input - nhận JSON logs từ LogstashTcpSocketAppender
  tcp {
    port => 5000
    codec => json_lines
    type => "springboot"
  }

  # Beats input - nhận từ Filebeat (optional)
  beats {
    port => 5044
    type => "filebeat"
  }
}
```

| Input type | Use case | Source |
|-----------|----------|--------|
| TCP | Direct từ app | LogstashTcpSocketAppender |
| Beats | File-based collection | Filebeat đọc log files |
| HTTP | Webhook/API | HTTP POST |
| Kafka | High-throughput | Kafka consumer |

### Filter Section

```conf
filter {
  # Parse JSON nếu chưa được parse
  if [message] =~ /^\{/ {
    json {
      source => "message"
    }
  }

  # Extract fields
  mutate {
    # Rename fields
    rename => { "logger_name" => "logger" }
    rename => { "thread_name" => "thread" }
    
    # Remove unwanted fields
    remove_field => ["host", "port", "@version"]
    
    # Convert types
    convert => { "level_value" => "integer" }
  }

  # Add geo information from client IP
  if [clientIp] {
    geoip {
      source => "clientIp"
    }
  }
}
```

### Output Section

```conf
output {
  elasticsearch {
    hosts => ["http://elasticsearch:9200"]
    index => "springboot-logs-%{+YYYY.MM.dd}"
    
    # Template cho mapping
    template_name => "springboot-logs"
    template_overwrite => true
  }

  # Debug: in ra stdout
  # stdout { codec => rubydebug }
}
```

---

## 6. Kibana Features

### Discover

Giao diện chính để search và browse logs.

**KQL (Kibana Query Language) examples:**

```
# Exact match
level: "ERROR"

# Wildcard
message: *timeout*

# Range
level_value > 30000

# Exists
traceId: *

# NOT
NOT level: "DEBUG"

# Combined
level: "ERROR" AND service: "order-service" AND NOT message: *timeout*
```

### Visualize

Các loại visualization phổ biến cho logging:

| Type | Use case |
|------|----------|
| Line chart | Log volume over time |
| Bar chart | Errors by service |
| Pie chart | Log level distribution |
| Data table | Top error messages |
| Metric | Total error count |
| Heat map | Errors by hour/day |

### Dashboard

Tips tạo dashboard hiệu quả:
- Đặt **time filter** ở góc trên phải
- Dùng **saved queries** cho common filters
- Tạo **drilldown** links giữa dashboard panels
- Share dashboard URL với team

---

## 7. Index Lifecycle Management

### Tự động xóa logs cũ

Tạo ILM Policy trong Kibana:

```
Menu → Stack Management → Index Lifecycle Policies → Create policy
```

Ví dụ policy:
- **Hot phase** (0-7 ngày): Active, searchable
- **Warm phase** (7-30 ngày): Read-only, ít tốn resource
- **Cold phase** (30-90 ngày): Archived, slow search
- **Delete phase** (>90 ngày): Xóa vĩnh viễn

### Cấu hình ILM qua API

```bash
curl -X PUT "localhost:9200/_ilm/policy/springboot-logs-policy" \
  -H 'Content-Type: application/json' \
  -d '{
    "policy": {
      "phases": {
        "hot": {
          "actions": {
            "rollover": {
              "max_size": "5GB",
              "max_age": "1d"
            }
          }
        },
        "delete": {
          "min_age": "30d",
          "actions": {
            "delete": {}
          }
        }
      }
    }
  }'
```

---

## 8. Troubleshooting

### Vấn đề thường gặp

#### 1. Kibana không hiển thị data

```bash
# Kiểm tra Elasticsearch có data không
curl http://localhost:9200/springboot-logs-*/_count

# Nếu count = 0, kiểm tra Logstash
docker-compose logs logstash

# Kiểm tra Spring Boot có gửi log không
docker-compose logs app | grep "logstash"
```

**Nguyên nhân phổ biến:**
- Logstash chưa start xong → đợi 1-2 phút
- Sai port → kiểm tra logback-spring.xml destination
- Network issue → kiểm tra docker network

#### 2. Connection refused khi gửi log

```bash
# Kiểm tra Logstash port
docker-compose exec logstash curl -v localhost:5000

# Kiểm tra network
docker network inspect springboot-logging_default
```

#### 3. Elasticsearch out of disk

```bash
# Kiểm tra disk usage
curl http://localhost:9200/_cat/allocation?v

# Xóa index cũ
curl -X DELETE "localhost:9200/springboot-logs-2024.01.*"

# Tăng disk watermark
curl -X PUT "localhost:9200/_cluster/settings" \
  -H 'Content-Type: application/json' \
  -d '{"persistent":{"cluster.routing.allocation.disk.watermark.high":"95%"}}'
```

#### 4. Logstash parse error

```bash
# Xem Logstash logs
docker-compose logs -f logstash

# Test pipeline config
docker-compose exec logstash logstash --config.test_and_exit
```

---

## 9. Tips & Tricks

### Useful KQL Queries

```bash
# Tìm request chậm nhất
level: "WARN" AND message: *latency*

# Tìm tất cả requests của 1 user
userId: "user-42"

# Tìm failed authentication
tags: "SECURITY" AND level: "WARN"

# Theo dõi 1 request xuyên suốt
traceId: "64f8e8b2a1c3d4e5"

# Tìm exception types
exception.class: "java.lang.NullPointerException"

# Errors trong 1 giờ qua
level: "ERROR" AND @timestamp > now-1h
```

### Performance Tips

1. **Index pattern theo ngày**: `springboot-logs-2024.01.15` → dễ xóa, dễ archive
2. **Không index tất cả fields**: Chỉ index fields cần search
3. **Dùng ILM**: Tự động quản lý lifecycle
4. **Tune Elasticsearch**: Tăng refresh_interval cho write-heavy workload

### Tích hợp Alerting

Kibana hỗ trợ alerting qua **Rules**:

1. **Menu** → **Stack Management** → **Rules**
2. **Create rule**
3. Loại: **Elasticsearch query**
4. Query: `level: "ERROR" AND service: "payment-service"`
5. Threshold: > 10 errors trong 5 phút
6. Action: Email, Slack, webhook

> **💡 Tip**: Bắt đầu với alert cho critical services (payment, auth), sau đó mở rộng dần.

---

## Tổng kết

| Bước | Hành động | Verify |
|------|-----------|--------|
| 1 | Start ELK Stack | `curl localhost:9200` |
| 2 | Cấu hình Logstash pipeline | `docker-compose logs logstash` |
| 3 | Cấu hình Spring Boot TCP appender | Check app logs |
| 4 | Generate log data | Call test APIs |
| 5 | Tạo Kibana Data View | Discover shows data |
| 6 | Search và filter | KQL queries work |
| 7 | Tạo Visualizations | Charts render |
| 8 | Tạo Dashboard | All panels visible |
| 9 | Setup ILM | Old indices cleaned up |

> **📖 Tiếp theo**: [Chương 9: Zipkin - Distributed Tracing Visualization](./09-zipkin-tracing.md)
