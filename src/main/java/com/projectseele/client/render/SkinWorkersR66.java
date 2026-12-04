package com.projectseele.client.render;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * R66: the parts of one body are skinned side by side. A Unit's skin is some twenty parts, each turned by its own
 * joints into its own array, and a moving Unit has nearly all of them to do again every frame: measured on the
 * combat tour with a shader pack, a quarter of the render thread's time (23.3% in skinAuthored). Nothing in one
 * part's skinning reads another's, so the render thread shares the parts out and takes its own share; it goes on
 * only when every part is done, and the bones are not touched meanwhile.
 * -Dprojectseele.skinThreadsR66=0: on the render thread alone, as before (the default is 3 helpers, and never
 * more than the processors less two).
 */
final class SkinWorkersR66
{
    private static final int HELPERS=Math.max(0,Math.min(Integer.getInteger("projectseele.skinThreadsR66",3),
            Runtime.getRuntime().availableProcessors()-2));
    private static final AtomicInteger NAMES=new AtomicInteger();
    private static final ExecutorService POOL=HELPERS<=0?null:Executors.newFixedThreadPool(HELPERS,work->
    {
        Thread thread=new Thread(work,"SEELE skin "+NAMES.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    });
    /** Review: parts skinned ahead, and how many of the calls shared them out. */
    static long parts,rounds;

    static boolean available(){return POOL!=null;}

    /**
     * Runs every task once and returns when all are over. One that throws is left to the caller, which finds its
     * work not done and does it itself, where the error belongs.
     */
    static void run(Runnable[] tasks)
    {
        if(tasks.length==0)return;
        AtomicInteger next=new AtomicInteger();
        Runnable drain=()->
        {
            for(int i;(i=next.getAndIncrement())<tasks.length;)
            {
                try{tasks[i].run();}
                catch(Throwable left){/* the caller does this part again and meets the error there */}
            }
        };
        int helpers=POOL==null?0:Math.min(HELPERS,tasks.length-1);
        CountDownLatch done=new CountDownLatch(helpers);
        for(int i=0;i<helpers;i++)POOL.execute(()->{try{drain.run();}finally{done.countDown();}});
        drain.run();
        boolean interrupted=false;
        while(true)
        {
            try{done.await();break;}
            catch(InterruptedException wait){interrupted=true;}
        }
        if(interrupted)Thread.currentThread().interrupt();
        parts+=tasks.length;rounds++;
    }

    private SkinWorkersR66(){}
}
