package com.twkevinzhang.extension_api;

import android.os.ParcelFileDescriptor;
import com.twkevinzhang.extension_api.IHostBroker;
import com.twkevinzhang.extension_api.ISourceCallback;

/** Breaking replacement for in-process Source class loading. */
oneway interface ISourceService {
    void execute(
        long requestId,
        int operation,
        in ParcelFileDescriptor request,
        in ISourceCallback callback,
        in IHostBroker broker
    );
    void cancel(long requestId);
    void close();
}
