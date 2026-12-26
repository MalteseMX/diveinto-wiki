package main

import (
	"context"
	"flag"
	"fmt"
	"os"
	"regexp"
	"runtime"
	"runtime/pprof"
	"strings"
	"sync"
	"sync/atomic"
	"time"
)

func runRaceMode() {
	fmt.Println("=== Data Race 复现模式 ===")
	counter := 0
	var wg sync.WaitGroup
	start := make(chan struct{})
	for i := 0; i < 8; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			<-start // 同步起跑，把 8 个 goroutine 的竞争真正打到同一瞬间
			for j := 0; j < 100000; j++ {
				counter++ // 故意无锁并发写！
			}
		}()
	}
	close(start)
	wg.Wait()
	fmt.Printf("无锁 counter 期望=800000, 实际=%d（丢了 %d 次更新！）\n", counter, 800000-counter)

	var safe atomic.Int64
	for i := 0; i < 8; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			for j := 0; j < 100000; j++ {
				safe.Add(1)
			}
		}()
	}
	wg.Wait()
	fmt.Printf("atomic 修复后 期望=800000, 实际=%d\n", safe.Load())
}

// 模拟线上常见的 Goroutine 泄漏：无缓冲 channel 无人读取 + 缺少 ctx 退出
func leakyWorker(ch <-chan int) {
	v := <-ch
	_ = v
}

func safeWorker(ctx context.Context, ch <-chan int) {
	select {
	case <-ctx.Done():
		return
	case v := <-ch:
		_ = v
	}
}

func runLeakMode(outDir string) error {
	fmt.Println("=== Goroutine 泄漏复现与采样模式 ===")
	base := runtime.NumGoroutine()
	fmt.Printf("基线 NumGoroutine = %d\n", base)

	for i := 0; i < 200; i++ {
		ch := make(chan int) // 无人往里写，也无人关闭
		go leakyWorker(ch)
	}
	time.Sleep(50 * time.Millisecond)
	leaked := runtime.NumGoroutine()
	fmt.Printf("注入 200 个泄漏 worker 后 NumGoroutine = %d (增长 +%d)\n", leaked, leaked-base)

	f, err := os.Create(outDir + "/goroutine.prof")
	if err != nil {
		return err
	}
	defer f.Close()
	if err := pprof.Lookup("goroutine").WriteTo(f, 0); err != nil {
		return err
	}
	fmt.Println("已导出泄漏快照:", outDir+"/goroutine.prof")

	// 对比：带 context.Context 的安全版本
	ctx, cancel := context.WithCancel(context.Background())
	for i := 0; i < 200; i++ {
		ch := make(chan int)
		go safeWorker(ctx, ch)
	}
	time.Sleep(20 * time.Millisecond)
	fmt.Printf("再起 200 个受控 worker 时 NumGoroutine = %d\n", runtime.NumGoroutine())
	cancel()
	time.Sleep(50 * time.Millisecond)
	fmt.Printf("调用 cancel() 后 NumGoroutine = %d (受控的 200 个全部回收，残留的仍是泄漏的 200 个)\n",
		runtime.NumGoroutine())
	return nil
}

// 故意低效：在热点循环里反复 Compile 正则并用 += 拼接字符串
func hotBadPath(n int) int {
	total := 0
	for i := 0; i < n; i++ {
		re := regexp.MustCompile(`\d+`)
		s := ""
		for j := 0; j < 40; j++ {
			s += "order-12345-"
		}
		if re.MatchString(s) {
			total += len(s)
		}
	}
	return total
}

var precompiledRe = regexp.MustCompile(`\d+`)

func hotGoodPath(n int) int {
	total := 0
	for i := 0; i < n; i++ {
		var b strings.Builder
		b.Grow(40 * 12)
		for j := 0; j < 40; j++ {
			b.WriteString("order-12345-")
		}
		s := b.String()
		if precompiledRe.MatchString(s) {
			total += len(s)
		}
	}
	return total
}

func runCPUMode(outDir string) error {
	fmt.Println("=== CPU 与 Heap Profile 采集模式 ===")
	cpuFile, err := os.Create(outDir + "/cpu.prof")
	if err != nil {
		return err
	}
	defer cpuFile.Close()
	if err := pprof.StartCPUProfile(cpuFile); err != nil {
		return err
	}

	t1 := time.Now()
	r1 := hotBadPath(25000)
	d1 := time.Since(t1)

	t2 := time.Now()
	r2 := hotGoodPath(25000)
	d2 := time.Since(t2)

	pprof.StopCPUProfile()

	heapFile, err := os.Create(outDir + "/heap.prof")
	if err != nil {
		return err
	}
	defer heapFile.Close()
	runtime.GC()
	if err := pprof.WriteHeapProfile(heapFile); err != nil {
		return err
	}

	fmt.Printf("hotBadPath : result=%d, cost=%v\n", r1, d1)
	fmt.Printf("hotGoodPath: result=%d, cost=%v\n", r2, d2)
	fmt.Printf("加速比 ≈ %.1fx\n", float64(d1)/float64(max(d2, 1)))
	fmt.Println("已导出:", outDir+"/cpu.prof", outDir+"/heap.prof")
	return nil
}

func main() {
	mode := flag.String("mode", "all", "mode: race | leak | cpu | all")
	out := flag.String("out", ".", "profile output dir")
	flag.Parse()

	switch *mode {
	case "race":
		runRaceMode()
	case "leak":
		if err := runLeakMode(*out); err != nil {
			panic(err)
		}
	case "cpu":
		if err := runCPUMode(*out); err != nil {
			panic(err)
		}
	default:
		runRaceMode()
		if err := runLeakMode(*out); err != nil {
			panic(err)
		}
		if err := runCPUMode(*out); err != nil {
			panic(err)
		}
	}
}
