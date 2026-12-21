/*
 * Copyright (c) 2026, WSO2 LLC. (https://www.wso2.com).
 *
 * WSO2 LLC. licenses this file to you under the Apache License,
 * Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package io.ballerina.stdlib.websub.observability;

import io.ballerina.runtime.api.Environment;
import io.ballerina.runtime.api.Module;
import io.ballerina.runtime.api.Runtime;
import io.ballerina.runtime.api.repository.Repository;
import io.ballerina.runtime.api.types.Parameter;
import io.ballerina.runtime.api.values.BObject;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Stand-ins for the runtime values the WebSub observability reads: objects that keep native data, and the
 * environment of a strand that keeps strand locals.
 */
public final class TestRuntime {

    private TestRuntime() {
    }

    /**
     * Creates an object that keeps the native data added to it and supports nothing else.
     *
     * @return the object
     */
    public static BObject object() {
        Map<String, Object> nativeData = new HashMap<>();
        return (BObject) Proxy.newProxyInstance(TestRuntime.class.getClassLoader(), new Class<?>[]{BObject.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "addNativeData" -> {
                        nativeData.put((String) args[0], args[1]);
                        yield null;
                    }
                    case "getNativeData" -> nativeData.get((String) args[0]);
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "test object";
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    /**
     * The environment of a strand: it keeps strand locals, or fails on every access to them when it is broken.
     */
    public static final class TestEnvironment extends Environment {

        private final Map<String, Object> strandLocals = new HashMap<>();
        private boolean broken;

        public void breakStrandLocals() {
            broken = true;
        }

        @Override
        public void setStrandLocal(String key, Object value) {
            failIfBroken();
            strandLocals.put(key, value);
        }

        @Override
        public Object getStrandLocal(String key) {
            failIfBroken();
            return strandLocals.get(key);
        }

        private void failIfBroken() {
            if (broken) {
                throw new IllegalStateException("the strand is gone");
            }
        }

        @Override
        public String getFunctionName() {
            return "test";
        }

        @Override
        public Parameter[] getFunctionPathParameters() {
            return new Parameter[0];
        }

        @Override
        public <T> T yieldAndRun(Supplier<T> supplier) {
            return supplier.get();
        }

        @Override
        public Runtime getRuntime() {
            throw new UnsupportedOperationException("getRuntime");
        }

        @Override
        public Module getCurrentModule() {
            throw new UnsupportedOperationException("getCurrentModule");
        }

        @Override
        public int getStrandId() {
            return 1;
        }

        @Override
        public String getStrandName() {
            return "test";
        }

        @Override
        public Repository getRepository() {
            throw new UnsupportedOperationException("getRepository");
        }
    }
}
