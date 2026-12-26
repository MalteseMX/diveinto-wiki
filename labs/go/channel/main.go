package main

import (
	"context"
	"errors"
	"fmt"
	"runtime"
	"sync"
	"time"
)

func demoUnbufferedVsBuffered() {
	fmt.Println("=== 1. 无缓冲 vs 有缓冲 Channel 交接时序 ===")
	start := time.Now()
	unbuf := make(chan string)
	go func() {
		time.Sleep(40 * time.Millisecond)
		fmt.Printf("[%3dms] 接收方准备读取无缓冲 chan\n", time.Since(start).Milliseconds())
		msg := <-unbuf
		fmt.Printf("[%3dms] 接收方收到: %s\n", time.Since(start).Milliseconds(), msg)
	}()
	fmt.Printf("[%3dms] 发送方准备写入无缓冲 chan（将阻塞直到接收方就位）\n", time.Since(start).Milliseconds())
	unbuf <- "hello-unbuf"
	fmt.Printf("[%3dms] 发送方写入完成\n", time.Since(start).Milliseconds())

	buf := make(chan string, 2)
	buf <- "msg-1"
	buf <- "msg-2"
	fmt.Printf("有缓冲 chan(cap=2) 连续写入 2 条未阻塞: len=%d cap=%d\n", len(buf), cap(buf))
	fmt.Printf("读出: %s, %s\n", <-buf, <-buf)
}

func demoSelectRandomness() {
	fmt.Println("\n=== 2. select 多路复用随机公平性 (10000 次) ===")
	c1 := make(chan int, 1)
	c2 := make(chan int, 1)
	cnt1, cnt2 := 0, 0
	for i := 0; i < 10000; i++ {
		c1 <- 1
		c2 <- 2
		select {
		case <-c1:
			cnt1++
			<-c2 // 清空另一个，保持下轮两边都就绪
		case <-c2:
			cnt2++
			<-c1
		}
	}
	fmt.Printf("两路同时就绪时: c1 被选中 %d 次 (%.1f%%), c2 被选中 %d 次 (%.1f%%)\n",
		cnt1, float64(cnt1)/100, cnt2, float64(cnt2)/100)
}

func catchPanic(name string, fn func()) {
	defer func() {
		if r := recover(); r != nil {
			fmt.Printf("  %-26s -> panic: %v\n", name, r)
		} else {
			fmt.Printf("  %-26s -> 正常返回\n", name)
		}
	}()
	fn()
}

func demoClosedAndNilChannel() {
	fmt.Println("\n=== 3. 已关闭 / nil Channel 行为实测 ===")
	ch := make(chan int, 1)
	ch <- 42
	close(ch)

	v1, ok1 := <-ch
	v2, ok2 := <-ch
	fmt.Printf("  已关闭 chan 第 1 次读取: val=%d, ok=%v（先读出缓冲区遗留值）\n", v1, ok1)
	fmt.Printf("  已关闭 chan 第 2 次读取: val=%d, ok=%v（读完后立刻返回零值+false）\n", v2, ok2)

	catchPanic("向已关闭 chan 发送", func() {
		ch <- 99
	})
	catchPanic("重复 close 已关闭 chan", func() {
		close(ch)
	})
	var nilCh chan int
	catchPanic("close nil chan", func() {
		close(nilCh)
	})

	// nil chan 在 select 中用于动态禁用分支（永不选中，也不报错）
	active := make(chan string, 1)
	active <- "ok"
	select {
	case <-nilCh:
		fmt.Println("  不应进入 nilCh 分支")
	case msg := <-active:
		fmt.Printf("  nilCh 分支被自动禁用，命中 active: %s\n", msg)
	}
}

func demoContextWorkerPool() {
	fmt.Println("\n=== 4. Context 级联取消 + Worker Pool 优雅退出 ===")
	before := runtime.NumGoroutine()

	parent, cancelParent := context.WithCancelCause(context.Background())
	child, cancelChild := context.WithTimeout(parent, 2*time.Second)
	defer cancelChild()

	jobs := make(chan int, 16)
	results := make(chan string, 16)

	var wg sync.WaitGroup
	for w := 1; w <= 3; w++ {
		wg.Add(1)
		go func(id int) {
			defer wg.Done()
			for {
				select {
				case <-child.Done():
					fmt.Printf("  [worker-%d] 收到取消信号: err=%v, cause=%v\n",
						id, child.Err(), context.Cause(child))
					return
				case job, ok := <-jobs:
					if !ok {
						return
					}
					time.Sleep(25 * time.Millisecond)
					results <- fmt.Sprintf("worker-%d finished job-%d", id, job)
				}
			}
		}(w)
	}

	for j := 1; j <= 5; j++ {
		jobs <- j
	}
	close(jobs)

	// 模拟 40ms 后上游调用方报错取消整个请求树
	time.AfterFunc(40*time.Millisecond, func() {
		cancelParent(errors.New("client disconnected"))
	})

	go func() {
		wg.Wait()
		close(results)
	}()

	completed := 0
	for res := range results {
		completed++
		fmt.Println("  结果:", res)
	}
	after := runtime.NumGoroutine()
	fmt.Printf("完成任务数=%d | Goroutine 数量: 启动前=%d, 退出后=%d（零泄漏）\n",
		completed, before, after)
}

func main() {
	demoUnbufferedVsBuffered()
	demoSelectRandomness()
	demoClosedAndNilChannel()
	demoContextWorkerPool()
}
