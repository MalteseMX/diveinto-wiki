public class InstructionReorderDemo {

    private static int x = 0, y = 0;
    private static int a = 0, b = 0;

    public static void main(String[] args) throws InterruptedException {
        int maxRounds = 100_000;
        int reorderCount = 0;
        int firstHitRound = -1;

        for (int i = 1; i <= maxRounds; i++) {
            x = 0; y = 0;
            a = 0; b = 0;

            Thread t1 = new Thread(() -> {
                a = 1;
                x = b;
            });
            Thread t2 = new Thread(() -> {
                b = 1;
                y = a;
            });

            t1.start();
            t2.start();
            t1.join();
            t2.join();

            if (x == 0 && y == 0) {
                reorderCount++;
                if (firstHitRound == -1) {
                    firstHitRound = i;
                    System.out.printf("First (x=0, y=0) observed at round #%d!%n", i);
                    return;
                }
            }
        }
        System.out.printf("Finished %d rounds, observed (x=0, y=0) %d times.%n", maxRounds, reorderCount);
    }
}
