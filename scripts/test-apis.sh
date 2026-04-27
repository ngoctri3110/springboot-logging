#!/bin/bash
# ===========================================================
# test-apis.sh — Generate log traffic by calling all demo APIs
# Usage: ./scripts/test-apis.sh [base_url] [iterations]
# ===========================================================
set -e

BASE_URL="${1:-http://localhost:8080}"
ITERATIONS="${2:-5}"

echo "============================================="
echo " Spring Boot Logging — API Test Script"
echo " Base URL:   $BASE_URL"
echo " Iterations: $ITERATIONS"
echo "============================================="
echo ""

for i in $(seq 1 "$ITERATIONS"); do
    echo "--- Iteration $i / $ITERATIONS ---"

    echo "[1] GET /api/users"
    curl -s "$BASE_URL/api/users" | head -c 300
    echo ""

    echo "[2] GET /api/users/1"
    curl -s "$BASE_URL/api/users/1" | head -c 300
    echo ""

    echo "[3] GET /api/users/2"
    curl -s "$BASE_URL/api/users/2" | head -c 300
    echo ""

    echo "[4] GET /api/users/999 (not found)"
    curl -s "$BASE_URL/api/users/999" | head -c 300
    echo ""

    echo "[5] GET /api/orders"
    curl -s "$BASE_URL/api/orders" | head -c 300
    echo ""

    echo "[6] GET /api/orders/$i"
    curl -s "$BASE_URL/api/orders/$i" | head -c 300
    echo ""

    echo "[7] POST /api/orders (create new order)"
    curl -s -X POST "$BASE_URL/api/orders" \
      -H "Content-Type: application/json" \
      -d "{\"productName\":\"Item-$i\",\"quantity\":$((i + 1)),\"price\":$((i * 10 + 99)).99}" \
      | head -c 300
    echo ""

    # Call the slow endpoint every 3rd iteration
    if [ $((i % 3)) -eq 0 ]; then
        echo "[8] GET /api/orders/slow (slow endpoint)"
        curl -s "$BASE_URL/api/orders/slow" | head -c 300
        echo ""
    fi

    # Request a non-existent order every 4th iteration (triggers warn/error)
    if [ $((i % 4)) -eq 0 ]; then
        echo "[9] GET /api/orders/999 (order not found)"
        curl -s "$BASE_URL/api/orders/999" | head -c 300
        echo ""
    fi

    # Invalid order (quantity=0) every 5th iteration
    if [ $((i % 5)) -eq 0 ]; then
        echo "[10] POST /api/orders (invalid — quantity=0)"
        curl -s -X POST "$BASE_URL/api/orders" \
          -H "Content-Type: application/json" \
          -d '{"productName":"BadItem","quantity":0,"price":10.00}' \
          | head -c 300
        echo ""
    fi

    echo ""
    sleep 0.5
done

echo "============================================="
echo " Done! Check the following UIs:"
echo "   Kibana:  http://localhost:5601"
echo "   Zipkin:  http://localhost:9411"
echo "   Grafana: http://localhost:3000 (admin/admin)"
echo "============================================="
