package main

import (
	"fmt"
	"runtime"
	"sync"
	"sync/atomic"
	"time"
)

func main() {
	// 固定为 4 个逻辑处理器 P，方便清晰观察 schedtrace 输出里的 [q0 q1 q2 q3]
	runtime.GOMAXPROCS(4)
	fmt.Printf("GOMAXPROCS=%d, NumCPU=%d\n", runtime.GOMAXPROCS(0), runtime.NumCPU())

	var wg sync.WaitGroup
	var done atomic.Int64

	// 阶段 1：启动 300 个偏 CPU 计算型 Goroutine，填满本地队列与全局队列
	for i := 0; i < 300; i++ {
		wg.Add(1)
		go func(id int) {
			defer wg.Done()
			sum := 0
			for j := 0; j < 25_000_000; j++ {
				sum += (j ^ id) & 7
			}
			// 中途主动 sleep 一次，制造阻塞/唤醒切换
			if id%3 == 0 {
				time.Sleep(150 * time.Millisecond)
			}
			done.Add(int64(sum & 1))
		}(i)
	}

	// 阶段 2：启动 100 个等待 Channel / 模拟 I/O 的 Goroutine
	ch := make(chan struct{})
	for i := 0; i < 100; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			select {
			case <-ch:
			case <-time.After(2200 * time.Millisecond):
			}
		}()
	}

	time.AfterFunc(2200*time.Millisecond, func() {
		close(ch)
	})

	fmt.Printf("Peak NumGoroutine=%d\n", runtime.NumGoroutine())
	wg.Wait()
	fmt.Printf("All done! checksum=%d, Final NumGoroutine=%d\n", done.Load(), runtime.NumGoroutine())
}
