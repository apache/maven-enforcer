/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
def LS = System.getProperty("line.separator")
File buildLog = new File(basedir, 'build.log')
assert buildLog.text.contains('Rule 0: org.apache.maven.enforcer.rules.dependency.RequireUpperBoundDeps failed with message:')

def message = 'Failed while enforcing RequireUpperBoundDeps. The error(s) are [' + LS+
        'Require upper bound dependencies error for org.apache.maven.plugins.enforcer.its:menforcer146-x:3.1. The managed version is above every requested version. Paths to dependency are:' + LS+
        '+-org.apache.maven.enforcer.its:menforcer146-a:1.0-SNAPSHOT' + LS+
        '  +-org.apache.maven.plugins.enforcer.its:menforcer146-b:1.0' + LS+
        '    +-org.apache.maven.plugins.enforcer.its:menforcer146-x:3.1 (version managed from 2.1)' + LS+
        LS+
        'To fix this, lower the managed version, or override it if it is inherited, in your <dependencyManagement> section:' + LS+
        '<dependencyManagement>' + LS+
        '  <dependencies>' + LS+
        '    <dependency>' + LS+
        '      <groupId>org.apache.maven.plugins.enforcer.its</groupId>' + LS+
        '      <artifactId>menforcer146-x</artifactId>' + LS+
        '      <version>2.1</version>' + LS+
        '    </dependency>' + LS+
        '  </dependencies>' + LS+
        '</dependencyManagement>' + LS+
        ']' + LS
assert buildLog.text.contains(message)
