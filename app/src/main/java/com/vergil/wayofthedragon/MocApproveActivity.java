package com.vergil.wayofthedragon;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;

/** Hộp hỏi "cho Mộc đọc công việc?". Mộc phải mở bằng startActivityForResult để biết chắc ai đang hỏi. */
public class MocApproveActivity extends Activity {
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (!MocAccess.PACKAGE.equals(getCallingPackage())) { finish(); return; }
        if (MocAccess.allowed(this)) { setResult(RESULT_OK); finish(); return; }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Cho Mộc đọc công việc?")
                .setMessage("Mộc sẽ đọc được tên, ngày giờ và trạng thái công việc để theo dõi và báo cáo. Mộc không sửa được dữ liệu, "
                        + "không thấy ghi chú, chi tiêu, mua sắm hay mã GitHub. Nếu bạn hỏi Aerith về công việc, danh sách đó được gửi tới ChatGPT.")
                .setNegativeButton("Không", (d, w) -> finish())
                .setPositiveButton("Cho phép", (d, w) -> { if (MocAccess.allow(this)) setResult(RESULT_OK); finish(); })
                .setOnCancelListener(d -> finish())
                .show();
    }
}
