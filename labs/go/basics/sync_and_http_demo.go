//go:build ignore

// 实跑方式（在 labs/go 目录下执行）：
//   go run basics/sync_and_http_demo.go
//
// 对应文章：docs/02-backend/go/00c-generics-sync-and-gin-web.md
package main

import (
	"bytes"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"sync/atomic"
)

// ---------- 1. Go 泛型与底层类型约束 ~ ----------

type Number interface {
	~int | ~int64 | ~float64
}

func Sum[T Number](vals []T) T {
	var total T
	for _, v := range vals {
		total += v
	}
	return total
}

func Contains[T comparable](slice []T, target T) bool {
	for _, v := range slice {
		if v == target {
			return true
		}
	}
	return false
}

type Score int // 自定义类型，底层类型是 int，依赖 ~int 才能传入 Sum

// ---------- 2. 迷你 Gin 洋葱模型模拟器（仅用于演示 Next/Abort/Copy 机制） ----------

type MiniContext struct {
	Req     *http.Request
	Params  map[string]string
	Logs    []string
	idx     int
	aborted bool
	chain   []func(*MiniContext)
}

func (c *MiniContext) Next() {
	c.idx++
	for c.idx < len(c.chain) && !c.aborted {
		c.chain[c.idx](c)
		c.idx++
	}
}

func (c *MiniContext) Abort(reason string) {
	c.aborted = true
	c.Logs = append(c.Logs, "ABORT:"+reason)
}

func (c *MiniContext) Copy() map[string]string {
	cp := make(map[string]string, len(c.Params))
	for k, v := range c.Params {
		cp[k] = v
	}
	return cp
}

func runMiniChain(chain []func(*MiniContext), authHeader string) []string {
	req := httptest.NewRequest(http.MethodGet, "/orders/42", nil)
	req.Header.Set("Authorization", authHeader)
	ctx := &MiniContext{
		Req:    req,
		Params: map[string]string{"id": "42"},
		idx:    -1,
		chain:  chain,
	}
	ctx.Next()
	return ctx.Logs
}

// ---------- 3. JSON Struct Tag 陷阱结构体 ----------

type BadOrderDTO struct {
	ID       int64  `json:"id"`
	Paid     bool   `json:"paid,omitempty"`     // false 会被吞掉！
	Discount int    `json:"discount,omitempty"` // 0 会被吞掉！
	secret   string `json:"secret"`             // 小写未导出字段，tag 白写！
}

type GoodOrderDTO struct {
	ID       int64 `json:"id"`
	Paid     *bool `json:"paid,omitempty"`     // 指针区分“未传 nil”与“false”
	Discount int   `json:"discount,omitempty"` // 演示对比
	ZeroBool bool  `json:"zero_bool,omitzero"` // Go 1.24+ omitzero 特性验证
}

func main() {
	fmt.Println("=== 1. Go 泛型与波浪号 ~ 约束 ===")
	scores := []Score{90, 85, 95}
	fmt.Printf("Sum([]Score) = %d | Contains(go, [java,go,py]) = %v\n",
		Sum(scores), Contains([]string{"java", "go", "py"}, "go"))

	fmt.Println("\n=== 2. sync 原语全家桶实测 ===")
	// 2.1 无锁并发写 vs Mutex vs atomic.Int64 + Go 1.25+ wg.Go()
	const goroutines = 20
	const loops = 5000
	var (
		unsafeCnt int
		safeCnt   int
		mu        sync.Mutex
		atomCnt   atomic.Int64
		wg        sync.WaitGroup
	)
	for range goroutines {
		wg.Go(func() { // Go 1.25+ 新语法！自动 Add(1) + defer Done()
			for range loops {
				unsafeCnt++ // 刻意展示数据竞争丢更新
				mu.Lock()
				safeCnt++
				mu.Unlock()
				atomCnt.Add(1)
			}
		})
	}
	wg.Wait()
	fmt.Printf("理论期望 = %d | unsafe=%d (丢了 %d!) | Mutex=%d | atomic.Int64=%d\n",
		goroutines*loops, unsafeCnt, goroutines*loops-unsafeCnt, safeCnt, atomCnt.Load())

	// 2.2 sync.Once & sync.OnceValue
	var initCalls atomic.Int64
	loadConfig := sync.OnceValue(func() string {
		initCalls.Add(1)
		return "db-dsn-initialized-once"
	})
	var wgOnce sync.WaitGroup
	for range 10 {
		wgOnce.Go(func() {
			_ = loadConfig()
		})
	}
	wgOnce.Wait()
	fmt.Printf("sync.OnceValue 并发调用 10 次 -> 实际初始化次数=%d, 值=%q\n",
		initCalls.Load(), loadConfig())

	// 2.3 sync.Pool 脏数据泄露坑 vs Reset
	badPool := sync.Pool{New: func() any { return new(bytes.Buffer) }}
	buf1 := badPool.Get().(*bytes.Buffer)
	buf1.WriteString("SECRET_USER_A_TOKEN")
	badPool.Put(buf1) // 忘记 Reset!
	buf2 := badPool.Get().(*bytes.Buffer)
	fmt.Printf("sync.Pool 忘记 Reset 复用读到: %q  <-- 严重串数据!\n", buf2.String())
	buf2.Reset()
	badPool.Put(buf2)
	buf3 := badPool.Get().(*bytes.Buffer)
	fmt.Printf("sync.Pool 调用 Reset 后读到: %q (安全)\n", buf3.String())

	// 2.4 sync.Map 基础演示
	var sm sync.Map
	sm.Store("k1", 100)
	v, loaded := sm.LoadOrStore("k1", 999)
	fmt.Printf("sync.Map LoadOrStore('k1',999) -> val=%v, alreadyLoaded=%v\n", v, loaded)

	// 2.5 sync.RWMutex 并发读
	var rw sync.RWMutex
	config := "v1"
	var wgRW sync.WaitGroup
	for range 5 {
		wgRW.Go(func() {
			rw.RLock()
			_ = config
			rw.RUnlock()
		})
	}
	wgRW.Wait()
	fmt.Println("sync.RWMutex 5 个并发读者完成（读锁互不阻塞）")

	fmt.Println("\n=== 3. 标准库 net/http Go 1.22+ 增强路由 ===")
	mux := http.NewServeMux()
	mux.HandleFunc("GET /users/{id}", func(w http.ResponseWriter, r *http.Request) {
		fmt.Fprintf(w, "user_id=%s", r.PathValue("id"))
	})
	rec := httptest.NewRecorder()
	req := httptest.NewRequest(http.MethodGet, "/users/u_2026", nil)
	mux.ServeHTTP(rec, req)
	body, _ := io.ReadAll(rec.Body)
	fmt.Printf("GET /users/u_2026 -> status=%d, body=%q\n", rec.Code, string(body))

	rec405 := httptest.NewRecorder()
	mux.ServeHTTP(rec405, httptest.NewRequest(http.MethodPost, "/users/u_2026", nil))
	fmt.Printf("POST /users/u_2026 -> status=%d (自动返回 Method Not Allowed)\n", rec405.Code)

	fmt.Println("\n=== 4. Gin 风格洋葱模型中间件（Next / Abort） ===")
	chain := []func(*MiniContext){
		func(c *MiniContext) {
			c.Logs = append(c.Logs, "M1-Trace-Start")
			c.Next()
			c.Logs = append(c.Logs, "M1-Trace-End")
		},
		func(c *MiniContext) {
			c.Logs = append(c.Logs, "M2-Auth-Check")
			if c.Req.Header.Get("Authorization") != "Bearer ok" {
				c.Abort("401")
				return
			}
			c.Next()
			c.Logs = append(c.Logs, "M2-Auth-After")
		},
		func(c *MiniContext) {
			cp := c.Copy()
			c.Logs = append(c.Logs, "Handler(id="+cp["id"]+")")
		},
	}
	fmt.Println("合法请求链:", strings.Join(runMiniChain(chain, "Bearer ok"), " -> "))
	fmt.Println("未授权请求链:", strings.Join(runMiniChain(chain, ""), " -> "))

	fmt.Println("\n=== 5. encoding/json 三大经典踩坑 ===")
	bad := BadOrderDTO{ID: 7, Paid: false, Discount: 0, secret: "top-secret"}
	badBytes, _ := json.Marshal(bad)
	fmt.Println("BadOrderDTO Marshal:", string(badBytes), "<-- paid/discount/secret 全丢!")

	paidFalse := false
	good := GoodOrderDTO{ID: 7, Paid: &paidFalse, Discount: 0, ZeroBool: false}
	goodBytes, _ := json.Marshal(good)
	fmt.Println("GoodOrderDTO Marshal:", string(goodBytes), "<-- *bool 保留了 paid:false!")

	// 数字精度丢失：2^53 + 1 = 9007199254740993
	raw := `{"order_id": 9007199254740993}`
	var mFloat map[string]any
	_ = json.Unmarshal([]byte(raw), &mFloat)
	fmt.Printf("普通 Unmarshal 到 any: type=%T, val=%.0f  <-- 精度 silently 被抹成 9007199254740992!\n",
		mFloat["order_id"], mFloat["order_id"])

	dec := json.NewDecoder(strings.NewReader(raw))
	dec.UseNumber()
	var mNum map[string]any
	_ = dec.Decode(&mNum)
	fmt.Printf("UseNumber() 解码:     type=%T, val=%s (无损!)\n",
		mNum["order_id"], mNum["order_id"])
}
