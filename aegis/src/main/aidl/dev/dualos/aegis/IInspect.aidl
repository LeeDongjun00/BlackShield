package dev.dualos.aegis;
import android.os.ParcelFileDescriptor;
import dev.dualos.aegis.IPageProgress;
interface IInspect {
    String pages(in ParcelFileDescriptor source, String name, String reference, in int[] selected, in ParcelFileDescriptor stage, in ParcelFileDescriptor scratch, IPageProgress progress);
    String inspect(in ParcelFileDescriptor source, String name, String reference, int member, in ParcelFileDescriptor stage, in ParcelFileDescriptor scratch);
}
