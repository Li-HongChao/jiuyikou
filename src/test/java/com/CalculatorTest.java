package com;

import org.springframework.boot.test.context.SpringBootTest;

import static java.util.Arrays.sort;

@SpringBootTest
public class CalculatorTest {
    public static void main(String[] args) {
    }


    //二分查找
    // 给定一个 n 个元素有序的（升序）整型数组 nums 和一个目标值 target  ，
    // 写一个函数搜索 nums 中的 target，如果 target 存在返回下标，否则返回 -1。
    //你必须编写一个具有 O(log n) 时间复杂度的算法。
    public int search(int[] nums, int target) {
        //二分查找-找中间值
        int[] a = new int[]{0,1};
        //左指针
        int left = 0;
        //右指针
        int right = nums.length - 1;

        while (left <= right) {
            //找中间值
            int mid = left + (right - left) / 2;

            if (nums[mid] == target) {
                return mid;
            }
            if (nums[mid] < target) {
                left = mid + 1;
            }
            if (nums[mid] > target) {
                right = mid + 1;
            }
        }
        return -1;
    }

}
